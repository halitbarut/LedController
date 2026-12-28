"""HTTPS + WebSocket API used by the app. See docs/API.md."""

from __future__ import annotations

import asyncio
import logging
import re
import socket
import time
from collections import defaultdict, deque
from typing import Any

from aiohttp import WSMsgType, web

from . import __version__, i18n, protocol
from .gate import Gate
from .led import Led, LedError
from .storage import Storage

log = logging.getLogger(__name__)

MAX_FAILURES = 10
FAILURE_WINDOW = 300
HTTP_STATUS = {
    "unauthorized": 401,
    "pairing_invalid": 403,
    "too_many_attempts": 429,
    "invalid_request": 400,
    "not_found": 404,
    "led_not_configured": 409,
    "internal_error": 500,
}
COLOR = re.compile(r"#[0-9a-fA-F]{6}")
PUBLIC_ROUTES = {"/api/v1/health", "/api/v1/pair"}

STORAGE = web.AppKey("storage", Storage)
LED = web.AppKey("led", Led)
SOCKETS = web.AppKey("sockets", dict)
FAILURES = web.AppKey("failures", defaultdict)
GATE = web.AppKey("gate", Gate)


class ApiError(Exception):
    def __init__(self, code: str):
        super().__init__(code)
        self.code = code


def is_percent(value: Any) -> bool:
    return type(value) is int and 0 <= value <= 100


def validate_command(body: dict[str, Any]) -> dict[str, Any]:
    checks = {
        "power": lambda value: type(value) is bool,
        "color": lambda value: isinstance(value, str) and COLOR.fullmatch(value) is not None,
        "brightness": is_percent,
        "speed": is_percent,
        "effect": lambda value: isinstance(value, str) and value in protocol.EFFECTS_BY_ID,
    }
    if not body or any(key not in checks or not checks[key](value) for key, value in body.items()):
        raise ApiError("invalid_request")
    if ("color" in body and "effect" in body) or (body.get("power") is False and len(body) > 1):
        raise ApiError("invalid_request")
    return body


async def read_body(request: web.Request) -> dict[str, Any]:
    try:
        body = await request.json()
    except ValueError as error:
        raise ApiError("invalid_request") from error
    if not isinstance(body, dict):
        raise ApiError("invalid_request")
    return body


def error_response(request: web.Request, code: str) -> web.Response:
    language = i18n.from_header(request.headers.get("Accept-Language"))
    body = {"error": {"code": code, "message": i18n.text(code, language)}}
    return web.json_response(body, status=HTTP_STATUS.get(code, 503))


def recent_failures(request: web.Request) -> deque:
    """Failed logins from this address. Old entries are dropped so the table stays small."""
    table, limit = request.app[FAILURES], time.monotonic() - FAILURE_WINDOW
    for address in list(table):
        while table[address] and table[address][0] < limit:
            table[address].popleft()
        if not table[address]:
            del table[address]
    return table[request.remote]


@web.middleware
async def errors(request: web.Request, handler):
    try:
        return await handler(request)
    except (ApiError, LedError) as error:
        return error_response(request, error.code)
    except web.HTTPNotFound:
        return error_response(request, "not_found")
    except web.HTTPException as error:
        if error.status >= 400:
            return error_response(request, "invalid_request")
        raise
    except Exception:
        log.exception("Unhandled error")
        return error_response(request, "internal_error")


@web.middleware
async def authentication(request: web.Request, handler):
    if request.path == "/api/v1/health":
        return await handler(request)
    if request.path not in PUBLIC_ROUTES:
        scheme, _, token = request.headers.get("Authorization", "").partition(" ")
        phone = request.app[STORAGE].authenticate(token) if scheme == "Bearer" and token else None
        # Behind a tunnel all visitors share one address, so a stranger's failures must not block paired phones.
        if phone is not None:
            request["phone"] = phone
            request.app[GATE].trust(request.transport)
            return await handler(request)
    failures = recent_failures(request)
    if len(failures) >= MAX_FAILURES:
        raise ApiError("too_many_attempts")
    if request.path not in PUBLIC_ROUTES:
        failures.append(time.monotonic())
        raise ApiError("unauthorized")
    return await handler(request)


def status(app: web.Application) -> dict[str, Any]:
    return {
        "server": {
            "name": socket.gethostname(),
            "version": __version__,
            "idle_timeout": app[STORAGE].config["idle_timeout"],
        },
        "led": app[LED].snapshot(),
    }


async def broadcast(app: web.Application) -> None:
    message = status(app)
    for ws in list(app[SOCKETS]):
        try:
            await ws.send_json(message)
        except (ConnectionError, RuntimeError):
            app[SOCKETS].pop(ws, None)


routes = web.RouteTableDef()


@routes.get("/api/v1/health")
async def health(_: web.Request) -> web.Response:
    return web.json_response({"service": "ledcontroller", "api": 1})


@routes.post("/api/v1/pair")
async def pair(request: web.Request) -> web.Response:
    body = await read_body(request)
    code, name = body.get("code"), body.get("name")
    if not isinstance(code, str) or not isinstance(name, str):
        raise ApiError("invalid_request")
    name = "".join(character for character in name if character.isprintable())  # It is shown in a terminal.
    if not 1 <= len(name.strip()) <= 60:
        raise ApiError("invalid_request")
    token = request.app[STORAGE].pair(code, name.strip())
    if token is None:
        recent_failures(request).append(time.monotonic())
        raise ApiError("pairing_invalid")
    log.info("Paired a new phone")
    return web.json_response({"token": token, "server": status(request.app)["server"]})


@routes.get("/api/v1/status")
async def get_status(request: web.Request) -> web.Response:
    return web.json_response(status(request.app))


@routes.post("/api/v1/connect")
async def connect(request: web.Request) -> web.Response:
    await request.app[LED].connect()
    return web.json_response(status(request.app))


@routes.post("/api/v1/command")
async def command(request: web.Request) -> web.Response:
    await request.app[LED].apply(validate_command(await read_body(request)))
    return web.json_response(status(request.app))


@routes.get("/api/v1/effects")
async def effects(_: web.Request) -> web.Response:
    return web.json_response(
        [{"id": item.id, "group": item.group, "colors": item.colors} for item in protocol.EFFECTS]
    )


@routes.post("/api/v1/scan")
async def scan_leds(request: web.Request) -> web.Response:
    return web.json_response(await request.app[LED].search())


@routes.put("/api/v1/led")
async def select_led(request: web.Request) -> web.Response:
    body = await read_body(request)
    address, name = body.get("address"), body.get("name")
    if not isinstance(address, str) or not re.fullmatch(r"[0-9A-Fa-f:-]{17,36}", address):
        raise ApiError("invalid_request")
    if not isinstance(name, str) or not 1 <= len(name.strip()) <= 60:
        raise ApiError("invalid_request")
    storage, led = request.app[STORAGE], request.app[LED]
    current = storage.config["led"]
    if current is None or current["address"] != address:
        await led.disconnect()
    storage.update_config(led={"address": address, "name": name.strip()})
    await broadcast(request.app)
    return web.json_response(status(request.app))


@routes.patch("/api/v1/settings")
async def settings(request: web.Request) -> web.Response:
    body = await read_body(request)
    timeout = body.get("idle_timeout")
    if set(body) != {"idle_timeout"} or type(timeout) is not int or not 10 <= timeout <= 86400:
        raise ApiError("invalid_request")
    request.app[STORAGE].update_config(idle_timeout=timeout)
    await broadcast(request.app)
    return web.json_response(status(request.app))


@routes.get("/api/v1/phones")
async def phones(request: web.Request) -> web.Response:
    return web.json_response(
        [
            {"id": phone["id"], "name": phone["name"], "this_phone": phone["id"] == request["phone"]["id"]}
            for phone in request.app[STORAGE].phones()
        ]
    )


@routes.delete("/api/v1/phones/{id}")
async def revoke(request: web.Request) -> web.Response:
    phone_id = request.match_info["id"]
    if phone_id == "me":
        phone_id = request["phone"]["id"]
    if not request.app[STORAGE].revoke(phone_id):
        raise ApiError("not_found")
    return web.json_response({})


@routes.get("/api/v1/live")
async def live(request: web.Request) -> web.WebSocketResponse:
    """Sends every status change. While one of these is open, the LED connection is kept."""
    ws = web.WebSocketResponse(heartbeat=20, max_msg_size=1024)
    await ws.prepare(request)
    sockets = request.app[SOCKETS]
    sockets[ws] = request["phone"]["id"]
    try:
        await ws.send_json(status(request.app))
        async for message in ws:
            if message.type == WSMsgType.ERROR:
                break
    finally:
        sockets.pop(ws, None)
    return ws


async def close_revoked(app: web.Application) -> None:
    """`ledcontroller revoke` runs in another process, so look for removed phones regularly."""
    while True:
        await asyncio.sleep(3)
        known = {phone["id"] for phone in app[STORAGE].phones()}
        for ws, phone_id in list(app[SOCKETS].items()):
            if phone_id not in known:
                await ws.close(code=4001, message=b"revoked")


async def background(app: web.Application):
    tasks = [
        asyncio.create_task(app[LED].release_when_idle(lambda: bool(app[SOCKETS]))),
        asyncio.create_task(close_revoked(app)),
    ]
    yield
    for task in tasks:
        task.cancel()
    await asyncio.gather(*tasks, return_exceptions=True)
    await app[LED].disconnect()


async def close_sockets(app: web.Application) -> None:
    for ws in list(app[SOCKETS]):
        await ws.close(code=1001, message=b"shutdown")


def create_app(storage: Storage) -> web.Application:
    app = web.Application(middlewares=[errors, authentication], client_max_size=16 * 1024)
    pending: set[asyncio.Task] = set()

    def led_changed() -> None:
        task = asyncio.get_running_loop().create_task(broadcast(app))
        pending.add(task)
        task.add_done_callback(pending.discard)

    app[STORAGE] = storage
    app[LED] = Led(storage, led_changed)
    app[SOCKETS] = {}
    app[FAILURES] = defaultdict(deque)
    app[GATE] = Gate()
    app.add_routes(routes)
    app.cleanup_ctx.append(background)
    app.on_shutdown.append(close_sockets)
    return app
