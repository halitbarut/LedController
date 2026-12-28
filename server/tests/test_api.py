import asyncio
import re
import time
from contextlib import asynccontextmanager
from urllib.parse import parse_qs, urlsplit

import pytest
from aiohttp.test_utils import TestClient, TestServer

from ledcontroller import api, i18n, protocol
from ledcontroller.cli import pairing_link
from ledcontroller.storage import Storage
from ledcontroller.tls import ensure_certificate, fingerprint


@asynccontextmanager
async def paired(storage):
    async with TestClient(TestServer(api.create_app(storage))) as client:
        code = storage.create_pairing_code()
        response = await client.post("/api/v1/pair", json={"code": code, "name": "Phone"})
        token = (await response.json())["token"]
        yield client, {"Authorization": f"Bearer {token}"}


def run(storage, scenario):
    async def main():
        async with paired(storage) as (client, headers):
            await scenario(client, headers)

    asyncio.run(main())


def test_every_route_except_health_and_pair_needs_a_token(radio, storage):
    async def scenario(client, _):
        for route in api.routes:
            if route.path in api.PUBLIC_ROUTES:
                continue
            client.app[api.FAILURES].clear()
            response = await client.request(route.method, route.path.replace("{id}", "me"))
            assert response.status == 401, route.path

    run(storage, scenario)
    assert radio.received == []


def test_pairing_code_works_once_and_expires(storage, monkeypatch):
    code = storage.create_pairing_code()
    assert storage.pair("wrong", "x") is None
    assert storage.pair(code, "x")
    assert storage.pair(code, "x") is None
    code = storage.create_pairing_code()
    later = time.time() + 601
    monkeypatch.setattr(time, "time", lambda: later)
    assert storage.pair(code, "x") is None


def test_secrets_are_not_stored_in_plain_text(storage):
    code = storage.create_pairing_code()
    assert code not in (storage.directory / "pairing.json").read_text()
    token = storage.pair(code, "x")
    assert token not in (storage.directory / "phones.json").read_text()


def test_repeated_failures_are_blocked(radio, storage):
    async def scenario(client, headers):
        for _ in range(api.MAX_FAILURES):
            response = await client.post("/api/v1/pair", json={"code": "guess", "name": "x"})
            assert response.status == 403
        response = await client.post("/api/v1/pair", json={"code": "guess", "name": "x"})
        assert response.status == 429
        # A stranger behind the same tunnel must not lock out a paired phone.
        assert (await client.get("/api/v1/status", headers=headers)).status == 200
        assert (await client.get("/api/v1/status", headers={"Authorization": "Bearer guess"})).status == 429

    run(storage, scenario)


def test_malformed_secrets_are_failed_attempts(radio, storage):
    async def scenario(client, headers):
        broken = {"Authorization": "Bearer \udcff\udcfe"}
        assert (await client.get("/api/v1/status", headers=broken)).status == 401
        assert (await client.post("/api/v1/pair", json={"code": "\ud800", "name": "x"})).status == 403

    run(storage, scenario)


def test_phone_names_cannot_control_the_terminal(storage):
    async def scenario(client, headers):
        body = {"code": storage.create_pairing_code(), "name": "\x1b[2JMy phone\n"}
        assert (await client.post("/api/v1/pair", json=body)).status == 200

    run(storage, scenario)
    assert storage.phones()[-1]["name"] == "[2JMy phone"


def test_command_reports_the_new_state(radio, storage):
    async def scenario(client, headers):
        response = await client.post("/api/v1/command", json={"color": "#ff8000"}, headers=headers)
        led = (await response.json())["led"]
        assert (led["status"], led["state"]["color"], led["state"]["power"]) == ("connected", "#FF8000", True)

    run(storage, scenario)
    assert radio.received == [protocol.power(True), protocol.color(255, 128, 0)]


@pytest.mark.parametrize(
    "body",
    [
        {}, [], {"power": 1}, {"color": "red"}, {"brightness": 101}, {"brightness": True}, {"speed": -1},
        {"effect": "nope"}, {"other": 1}, {"color": "#FFFFFF", "effect": "jump_3"},
        {"power": False, "brightness": 5},
    ],
)  # fmt: skip
def test_invalid_commands_are_rejected(radio, storage, body):
    async def scenario(client, headers):
        assert (await client.post("/api/v1/command", json=body, headers=headers)).status == 400

    run(storage, scenario)
    assert radio.received == []


def test_failure_is_an_error_in_the_phones_language(radio, storage):
    radio.present = False

    async def scenario(client, headers):
        for language in i18n.LANGUAGES:
            response = await client.post(
                "/api/v1/command", json={"power": True}, headers={**headers, "Accept-Language": language}
            )
            error = (await response.json())["error"]
            assert response.status == 503
            assert error == {"code": "led_not_found", "message": i18n.text("led_not_found", language)}

    run(storage, scenario)


def test_live_updates_and_revoked_phone(radio, storage):
    async def scenario(client, headers):
        async with client.ws_connect("/api/v1/live", headers=headers) as ws:
            assert (await ws.receive_json())["led"]["status"] == "disconnected"
            await client.post("/api/v1/connect", headers=headers)
            assert (await ws.receive_json(timeout=2))["led"]["status"] in ("connecting", "connected")
        assert (await client.delete("/api/v1/phones/me", headers=headers)).status == 200
        assert (await client.get("/api/v1/status", headers=headers)).status == 401

    run(storage, scenario)


def test_settings_and_led_selection(radio, storage):
    async def scenario(client, headers):
        response = await client.patch("/api/v1/settings", json={"idle_timeout": 300}, headers=headers)
        assert (await response.json())["server"]["idle_timeout"] == 300
        assert (await client.patch("/api/v1/settings", json={"idle_timeout": 1}, headers=headers)).status == 400
        body = {"address": "BE:00:00:00:00:02", "name": "Desk"}
        assert (await client.put("/api/v1/led", json=body, headers=headers)).status == 200

    run(storage, scenario)
    assert storage.config["led"]["name"] == "Desk"


def test_pairing_link(tmp_path):
    storage = Storage(tmp_path)
    query = parse_qs(urlsplit(pairing_link(storage, ["led.example:10000"])).query)
    assert query["h"][0].startswith("led.example:10000,")
    assert query["f"][0] == fingerprint(ensure_certificate(tmp_path)[0])
    assert len(query["f"][0]) == 43
    assert storage.pair(query["c"][0], "x")


def test_every_text_is_translated():
    for key, entry in i18n.TEXTS.items():
        assert set(entry) == set(i18n.LANGUAGES), key
        assert sorted(re.findall(r"{\w+}", entry["en"])) == sorted(re.findall(r"{\w+}", entry["tr"]))
