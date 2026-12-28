import asyncio
import socket
import ssl

import pytest
from aiohttp import web

from ledcontroller import gate
from ledcontroller.api import GATE, create_app
from ledcontroller.tls import ssl_context


def request(token):
    return f"GET /api/v1/status HTTP/1.1\r\nHost: x\r\nAuthorization: Bearer {token}\r\n\r\n".encode()


def run(storage, scenario):
    async def main():
        app = create_app(storage)
        runner = web.AppRunner(app)
        await runner.setup()
        with socket.create_server(("127.0.0.1", 0)) as listener:
            listener.setblocking(False)
            serving = asyncio.create_task(app[GATE].serve(listener, runner.server, ssl_context(storage.directory)))
            port = listener.getsockname()[1]
            try:
                await scenario(port, storage.pair(storage.create_pairing_code(), "Phone"))
            finally:
                serving.cancel()
                await asyncio.gather(serving, return_exceptions=True)
                await runner.cleanup()

    asyncio.run(main())


async def connect(port, tls=True):
    context = ssl.create_default_context()
    context.check_hostname, context.verify_mode = False, ssl.CERT_NONE
    return await asyncio.open_connection("127.0.0.1", port, ssl=context if tls else None)


async def is_closed(reader):
    try:
        return await asyncio.wait_for(reader.read(), 2) == b""
    except (ConnectionError, ssl.SSLError):
        return True
    except asyncio.TimeoutError:
        return False


async def answer(connection, token):
    connection[1].write(request(token))
    head = await asyncio.wait_for(connection[0].readuntil(b"\r\n\r\n"), 2)
    length = next(int(line.split(b":")[1]) for line in head.split(b"\r\n") if line.startswith(b"Content-Length"))
    await connection[0].readexactly(length)
    return int(head.split()[1])


@pytest.mark.parametrize("tls", [True, False])
def test_silent_connections_are_dropped(radio, storage, monkeypatch, tls):
    monkeypatch.setattr(gate, "GRACE", 0.3)

    async def scenario(port, _):
        assert await is_closed((await connect(port, tls))[0])

    run(storage, scenario)


def test_only_a_valid_key_keeps_a_connection_open(radio, storage, monkeypatch):
    monkeypatch.setattr(gate, "GRACE", 0.3)

    async def scenario(port, token):
        phone, stranger = await connect(port), await connect(port)
        assert await answer(phone, token) == 200
        assert await answer(stranger, "guess") == 401
        assert await is_closed(stranger[0])
        assert await answer(phone, token) == 200

    run(storage, scenario)


def test_a_flood_does_not_keep_phones_out(radio, storage, monkeypatch):
    monkeypatch.setattr(gate, "MAX_WAITING_PER_ADDRESS", 5)

    async def scenario(port, token):
        before = await connect(port)
        assert await answer(before, token) == 200
        flood = [await connect(port, tls=False) for _ in range(20)]
        assert await answer(await connect(port), token) == 200
        assert await answer(before, token) == 200
        assert await is_closed(flood[0][0])

    run(storage, scenario)
