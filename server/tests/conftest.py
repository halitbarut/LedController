import asyncio
from types import SimpleNamespace

import pytest

from ledcontroller import led as led_module
from ledcontroller import protocol
from ledcontroller.storage import Storage


class FakeRadio:
    """Stands in for Bluetooth and records what a real LED would have received."""

    def __init__(self):
        self.received: list[bytes] = []
        self.present = True
        self.ignore = 0  # number of upcoming frames that get lost
        self.connect_failures = 0
        self.connections = 0
        self.notify = True
        self.flicker = False  # the link drops and comes back while connecting
        self.writing = 0
        self.overlapped = False


@pytest.fixture
def radio(monkeypatch):
    fake = FakeRadio()

    class Scanner:
        @staticmethod
        async def find_device_by_address(address, timeout):
            return SimpleNamespace(address=address, name="ELK-BLEDOB") if fake.present else None

    class Client:
        def __init__(self, device, timeout, disconnected_callback):
            self.is_connected = False
            self.callback = disconnected_callback
            self.reply = None
            self.services = SimpleNamespace(get_characteristic=self.characteristic)

        def characteristic(self, uuid):
            if uuid == protocol.NOTIFY_UUID and not fake.notify:
                return None
            return SimpleNamespace(uuid=uuid, properties=["notify"])

        async def connect(self):
            if fake.connect_failures:
                fake.connect_failures -= 1
                raise led_module.BleakError("busy")
            fake.connections += 1
            if fake.flicker:
                self.callback(self)
            self.is_connected = True

        async def disconnect(self):
            self.is_connected = False
            self.callback(self)

        async def start_notify(self, _, callback):
            self.reply = callback

        async def write_gatt_char(self, _, frame, response):
            assert response is False
            fake.writing += 1
            fake.overlapped |= fake.writing > 1
            await asyncio.sleep(0)
            fake.writing -= 1
            if fake.ignore:
                fake.ignore -= 1
                return
            fake.received.append(frame)
            if self.reply:
                self.reply(None, bytearray(frame))

    monkeypatch.setattr(led_module, "BleakScanner", Scanner)
    monkeypatch.setattr(led_module, "BleakClient", Client)
    monkeypatch.setattr(led_module, "REPLY_TIMEOUT", 0.02)
    monkeypatch.setattr(led_module, "CONNECT_PAUSES", (0, 0, 0, 0, 0))
    return fake


@pytest.fixture
def storage(tmp_path):
    store = Storage(tmp_path / "data")
    store.update_config(led={"address": "BE:00:00:00:00:01", "name": "ELK-BLEDOB"})
    return store
