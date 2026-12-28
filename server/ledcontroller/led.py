"""Bluetooth side: connects on demand, confirms every command, lets go when idle."""

from __future__ import annotations

import asyncio
import logging
import time
from collections.abc import Callable
from typing import Any

from bleak import BleakClient, BleakScanner
from bleak.exc import BleakError

from . import protocol
from .storage import Storage

log = logging.getLogger(__name__)

SCAN_TIMEOUT = 8.0
CONNECT_TIMEOUT = 12.0
# With a weak signal the link often drops right after connecting, and trying again soon helps.
CONNECT_PAUSES = (0, 0.5, 1, 2, 3)  # seconds to wait before each attempt
CONNECT_DEADLINE = 30.0  # no new attempt starts after this many seconds
REPLY_TIMEOUT = 0.7
SEND_ATTEMPTS = 3
# The light may have been turned off elsewhere, and a dark LED confirms a color without lighting up. So "on" goes
# along with every change. It is skipped for this many seconds, to keep up with a finger on the color wheel.
ON_STAYS_VALID = 2.0
# Bluetooth stacks raise a mix of their own, OS and timeout errors.
BLUETOOTH_ERRORS = (BleakError, OSError, asyncio.TimeoutError, EOFError)


class LedError(Exception):
    def __init__(self, code: str):
        super().__init__(code)
        self.code = code


async def scan(timeout: float = 6.0) -> list[dict[str, Any]]:
    try:
        found = await BleakScanner.discover(timeout=timeout, return_adv=True)
    except BLUETOOTH_ERRORS as error:
        log.warning("Bluetooth scan failed: %s", error)
        raise LedError("bluetooth_unavailable") from error
    leds = []
    for device, advertisement in found.values():
        name = (advertisement.local_name or device.name or "").strip()  # Some LEDs pad their name.
        if protocol.is_supported_name(name):
            leds.append({"address": device.address, "name": name, "rssi": advertisement.rssi})
    return sorted(leds, key=lambda led: led["rssi"], reverse=True)


class Led:
    def __init__(self, storage: Storage, on_change: Callable[[], None] = lambda: None):
        self._storage = storage
        self._on_change = on_change
        self._lock = asyncio.Lock()  # The LED accepts a single connection: one job at a time.
        self._client: BleakClient | None = None
        self._replies: asyncio.Queue[bytes] = asyncio.Queue()
        self._can_reply = False
        self._turned_on_at: float | None = None
        self.connecting = False
        self.error: str | None = None
        self.state = storage.state
        self.last_used = time.monotonic()

    @property
    def connected(self) -> bool:
        return self._client is not None and self._client.is_connected

    def snapshot(self) -> dict[str, Any]:
        led = self._storage.config["led"]
        if led is None:
            status = "not_configured"
        elif self.connected:
            status = "connected"
        elif self.connecting:
            status = "connecting"
        else:
            status = "error" if self.error else "disconnected"
        return {"status": status, "error": self.error, "device": led, "state": self.state}

    async def connect(self) -> None:
        async with self._lock:
            await self._connect()
            self.error = None
        self._on_change()

    async def _connect(self) -> None:
        self.last_used = time.monotonic()
        if self.connected:
            return
        led = self._storage.config["led"]
        if led is None:
            raise LedError("led_not_configured")
        self.connecting, self.error = True, None
        self._on_change()
        try:
            await self._open(led["address"])
        except LedError as error:
            self.error = error.code
            await self._close()
            raise
        except BaseException:
            await self._close()
            raise
        finally:
            self.connecting = False
            self.last_used = time.monotonic()
            self._on_change()

    async def _open(self, address: str) -> None:
        await self._close()
        started, seen = time.monotonic(), False
        for attempt, pause in enumerate(CONNECT_PAUSES, 1):
            if time.monotonic() - started > CONNECT_DEADLINE:
                break
            await asyncio.sleep(pause)
            try:
                device = await BleakScanner.find_device_by_address(address, timeout=SCAN_TIMEOUT)
            except BLUETOOTH_ERRORS as error:
                log.warning("Bluetooth scan failed: %s", error)
                raise LedError("bluetooth_unavailable") from error
            if device is None:
                if not seen:
                    raise LedError("led_not_found")
                continue
            seen = True
            client = BleakClient(device, timeout=CONNECT_TIMEOUT, disconnected_callback=self._disconnected)
            self._client = client
            try:
                await client.connect()
                if client.services.get_characteristic(protocol.WRITE_UUID) is None:
                    raise LedError("led_unsupported")
                notify = client.services.get_characteristic(protocol.NOTIFY_UUID)
                self._can_reply = notify is not None and "notify" in notify.properties
                if self._can_reply:
                    await client.start_notify(notify, lambda _, data: self._replies.put_nowait(bytes(data)))
                if not client.is_connected:
                    raise BleakError("connection lost during setup")
                log.info("Connected to %s", address)
                return
            except BLUETOOTH_ERRORS as error:
                log.warning("Connection attempt %d failed: %s", attempt, error)
                await self._close()
        raise LedError("led_connection_failed")

    def _disconnected(self, client: BleakClient) -> None:
        # BlueZ can drop and restore the link while connecting, so the client is kept here:
        # forgetting it would leave the LED connected with nobody able to release it.
        if client is self._client and not self.connecting:
            log.info("LED disconnected")
            self._on_change()

    async def _close(self) -> None:
        client, self._client = self._client, None
        if client is not None:
            try:
                await client.disconnect()
            except BLUETOOTH_ERRORS as error:
                log.warning("Disconnect failed: %s", error)

    async def disconnect(self) -> None:
        async with self._lock:
            await self._close()
            self.error = None
        self._on_change()

    async def search(self) -> list[dict[str, Any]]:
        """Find nearby LEDs. A connected LED is invisible to scans, so it is released first."""
        async with self._lock:
            await self._close()
            self.error = None
            self._on_change()
            return await scan()

    async def _send(self, frame: bytes) -> None:
        """Write a frame and wait for the LED to echo it back.

        The LED does not support acknowledged writes, so the echo is the only proof of delivery.
        """
        for attempt in range(1, SEND_ATTEMPTS + 1):
            await self._connect()
            while not self._replies.empty():
                self._replies.get_nowait()
            try:
                await self._client.write_gatt_char(protocol.WRITE_UUID, frame, response=False)
                if not self._can_reply:
                    await asyncio.sleep(0.1)
                    return
                await asyncio.wait_for(self._echo_of(frame), REPLY_TIMEOUT)
                return
            except BLUETOOTH_ERRORS as error:
                log.warning("Command attempt %d failed: %r", attempt, error)
                if attempt == SEND_ATTEMPTS - 1:
                    await self._close()  # Last chance: start over with a fresh connection.
        self.error = "led_no_reply"
        self._on_change()
        raise LedError("led_no_reply")

    async def _echo_of(self, frame: bytes) -> None:
        while await self._replies.get() != frame:
            pass

    def _surely_on(self) -> bool:
        return self._turned_on_at is not None and time.monotonic() - self._turned_on_at < ON_STAYS_VALID

    async def apply(self, command: dict[str, Any]) -> None:
        """Send the requested changes. State is saved step by step, only after the LED replied."""
        async with self._lock:
            steps: list[tuple[bytes, dict[str, Any]]] = []
            if "power" in command:
                steps.append((protocol.power(command["power"]), {"power": command["power"]}))
            elif not self._surely_on():
                steps.append((protocol.power(True), {"power": True}))
            if "color" in command:
                value = command["color"]
                rgb = bytes.fromhex(value[1:])
                steps.append((protocol.color(*rgb), {"color": value.upper(), "mode": "color"}))
            if "effect" in command:
                code = protocol.EFFECTS_BY_ID[command["effect"]].code
                steps.append((protocol.effect(code), {"effect": command["effect"], "mode": "effect"}))
                if "speed" not in command:
                    steps.append((protocol.speed(self.state["speed"]), {}))
            if "speed" in command:
                steps.append((protocol.speed(command["speed"]), {"speed": command["speed"]}))
            if "brightness" in command:
                steps.append((protocol.brightness(command["brightness"]), {"brightness": command["brightness"]}))
            try:
                for frame, change in steps:
                    await self._send(frame)
                    self.state = {**self.state, **change}
                    if "power" in change:
                        self._turned_on_at = time.monotonic() if change["power"] else None
                self.error = None
            finally:
                self._storage.save_state(self.state)
                self.last_used = time.monotonic()
                self._on_change()

    async def release_when_idle(self, in_use: Callable[[], bool]) -> None:
        """Disconnect once no app has been open for `idle_timeout` seconds."""
        while True:
            await asyncio.sleep(1)
            if in_use():
                self.last_used = time.monotonic()
            elif self.connected and not self._lock.locked():
                if time.monotonic() - self.last_used >= self._storage.config["idle_timeout"]:
                    log.info("No app is open, releasing the LED")
                    await self.disconnect()
