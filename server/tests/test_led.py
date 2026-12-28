import asyncio
from types import SimpleNamespace

import pytest

from ledcontroller import led as led_module
from ledcontroller import protocol
from ledcontroller.led import Led, LedError


def test_frames_match_the_documented_protocol():
    assert protocol.color(255, 0, 0).hex() == "7e070503ff000010ef"
    assert protocol.brightness(50).hex() == "7e04013201ff0201ef"
    assert protocol.effect(protocol.EFFECTS_BY_ID["crossfade_7"].code).hex() == "7e07038a03ffff00ef"
    assert protocol.speed(100).hex() == "7e070264ffffff00ef"
    assert len(protocol.EFFECTS_BY_ID) == 22


def test_effect_turns_the_led_on_and_is_remembered(radio, storage):
    async def run():
        led = Led(storage)
        await led.apply({"effect": "crossfade_7", "speed": 30})
        assert radio.received == [protocol.power(True), protocol.effect(0x8A), protocol.speed(30)]

    asyncio.run(run())
    assert storage.state["effect"] == "crossfade_7"
    assert storage.state["mode"] == "effect"
    assert storage.state["speed"] == 30
    assert storage.state["power"] is True


def test_change_lights_an_led_that_was_turned_off_elsewhere(radio, storage, monkeypatch):
    async def run():
        led = Led(storage)
        await led.apply({"power": True})
        monkeypatch.setattr(led_module, "ON_STAYS_VALID", 0)  # time passes and another app turns the light off
        for command, frame in (
            ({"color": "#FF0000"}, protocol.color(255, 0, 0)),
            ({"brightness": 40}, protocol.brightness(40)),
        ):
            radio.received.clear()
            await led.apply(command)
            assert radio.received == [protocol.power(True), frame]

    asyncio.run(run())


def test_quick_changes_send_on_only_once(radio, storage):
    async def run():
        led = Led(storage)
        for value in (10, 20, 30):
            await led.apply({"brightness": value})
        assert radio.received.count(protocol.power(True)) == 1
        await led.apply({"power": False})
        radio.received.clear()
        await led.apply({"brightness": 40})
        assert radio.received == [protocol.power(True), protocol.brightness(40)]

    asyncio.run(run())


def test_lost_command_is_sent_again(radio, storage):
    radio.ignore = 1
    asyncio.run(Led(storage).apply({"power": True}))
    assert radio.received == [protocol.power(True)]
    assert radio.connections == 1


def test_connection_is_renewed_before_the_last_attempt(radio, storage):
    radio.ignore = 2
    asyncio.run(Led(storage).apply({"power": True}))
    assert radio.connections == 2


def test_silent_led_is_reported_and_state_is_not_changed(radio, storage):
    radio.ignore = 99

    async def run():
        led = Led(storage)
        with pytest.raises(LedError) as error:
            await led.apply({"power": True})
        assert error.value.code == "led_no_reply"

    asyncio.run(run())
    assert storage.state["power"] is None


def test_missing_led_can_be_retried(radio, storage):
    async def run():
        led = Led(storage)
        radio.present = False
        with pytest.raises(LedError) as error:
            await led.connect()
        assert error.value.code == "led_not_found"
        assert led.snapshot()["status"] == "error"
        radio.present = True
        await led.connect()
        assert led.snapshot()["status"] == "connected"
        assert led.snapshot()["error"] is None

    asyncio.run(run())


def test_failed_connection_is_retried(radio, storage):
    radio.connect_failures = 4
    asyncio.run(Led(storage).connect())
    assert radio.connections == 1


def test_connecting_gives_up_after_the_last_attempt(radio, storage):
    radio.connect_failures = 99
    with pytest.raises(LedError) as error:
        asyncio.run(Led(storage).connect())
    assert error.value.code == "led_connection_failed"
    assert radio.connect_failures == 94


def test_link_that_flickers_while_connecting_is_not_forgotten(radio, storage):
    radio.flicker = True

    async def run():
        led = Led(storage)
        await led.connect()
        assert led.connected
        await led.apply({"power": True})
        assert radio.connections == 1
        await led.disconnect()
        assert not led.connected

    asyncio.run(run())


def test_parallel_commands_share_one_connection_without_overlapping(radio, storage):
    async def run():
        led = Led(storage)
        await asyncio.gather(*(led.apply({"power": True, "brightness": value}) for value in range(20)))

    asyncio.run(run())
    assert radio.connections == 1
    assert not radio.overlapped
    assert len(radio.received) == 40


def test_led_without_reply_channel_still_works(radio, storage):
    radio.notify = False
    asyncio.run(Led(storage).apply({"power": False}))
    assert radio.received == [protocol.power(False)]


def test_led_is_released_only_when_no_app_is_open(radio, storage, monkeypatch):
    real_sleep = asyncio.sleep
    monkeypatch.setattr(led_module.asyncio, "sleep", lambda _: real_sleep(0.001))
    storage.update_config(idle_timeout=0)

    async def run():
        led, open_apps = Led(storage), [1]
        await led.connect()
        watcher = asyncio.create_task(led.release_when_idle(lambda: bool(open_apps)))
        await real_sleep(0.05)
        assert led.connected
        open_apps.clear()
        await real_sleep(0.05)
        assert not led.connected
        watcher.cancel()

    asyncio.run(run())


def test_search_releases_the_led_and_a_connection_waits_for_it(radio, storage, monkeypatch):
    async def run():
        led = Led(storage)
        await led.connect()

        async def slow_scan():
            assert not led.connected
            await asyncio.sleep(0.02)
            assert not led.connected
            return ["found"]

        monkeypatch.setattr(led_module, "scan", slow_scan)
        found, _ = await asyncio.gather(led.search(), led.connect())
        assert found == ["found"]
        assert led.connected

    asyncio.run(run())


def test_scan_lists_supported_leds_strongest_first(monkeypatch):
    async def discover(timeout, return_adv):
        names = {"A": ("ELK-BLEDOB   ", -80), "B": ("Headphones", -20), "C": ("ELK-BLEDOM", -50), "D": (None, -10)}
        return {
            address: (SimpleNamespace(address=address, name=None), SimpleNamespace(local_name=name, rssi=rssi))
            for address, (name, rssi) in names.items()
        }

    monkeypatch.setattr(led_module, "BleakScanner", SimpleNamespace(discover=discover))
    assert [led["name"] for led in asyncio.run(led_module.scan())] == ["ELK-BLEDOM", "ELK-BLEDOB"]
