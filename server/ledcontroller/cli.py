"""The `ledcontroller` command."""

from __future__ import annotations

import argparse
import asyncio
import ipaddress
import logging
import shutil
import socket
import subprocess
import sys
from pathlib import Path
from urllib.parse import urlencode

import segno
from aiohttp import web

from . import __version__, i18n
from .api import GATE, create_app
from .led import LedError, scan
from .public import PublicError, turn_off, turn_on
from .storage import PAIRING_LIFETIME, Storage, default_data_dir
from .tls import ensure_certificate, fingerprint, ssl_context


def reachable_addresses() -> list[str]:
    """Addresses a phone could use: home network first, then Tailscale, then the .local name."""
    found: list[str] = []
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as probe:
            probe.connect(("192.0.2.1", 9))  # Only picks a route, sends nothing.
            found.append(probe.getsockname()[0])
    except OSError:
        pass
    if tailscale := shutil.which("tailscale"):
        try:
            result = subprocess.run([tailscale, "ip", "-4"], capture_output=True, text=True, timeout=5)
            found += result.stdout.split()
        except (OSError, subprocess.TimeoutExpired):
            pass
    usable = []
    for address in found:
        try:
            if not ipaddress.ip_address(address).is_loopback:
                usable.append(address)
        except ValueError:
            continue
    usable.append(f"{socket.gethostname().split('.')[0]}.local")
    return list(dict.fromkeys(usable))


async def serve(storage: Storage) -> None:
    app, config = create_app(storage), storage.config
    runner = web.AppRunner(app, handle_signals=True, access_log=None, shutdown_timeout=5)
    await runner.setup()
    try:
        with socket.create_server((config["host"], config["port"]), backlog=128) as listener:
            listener.setblocking(False)
            logging.info("Listening on port %s", config["port"])
            await app[GATE].serve(listener, runner.server, ssl_context(storage.directory))
    finally:
        await runner.cleanup()


def pairing_link(storage: Storage, extra_hosts: list[str]) -> str:
    certificate, _ = ensure_certificate(storage.directory)
    public = storage.config["public_address"]
    hosts = list(dict.fromkeys([*extra_hosts, *reachable_addresses(), *([public] if public else [])]))
    query = {
        "h": ",".join(hosts),
        "p": storage.config["port"],
        "f": fingerprint(certificate),
        "c": storage.create_pairing_code(),
    }
    return "ledcontroller://pair?" + urlencode(query)


def setup(storage: Storage, say) -> int:
    print(say("scanning"))
    try:
        leds = asyncio.run(scan(8))
    except LedError as error:
        print(say(error.code), say("scan_retry"), sep="\n")
        return 1
    if not leds:
        print(say("scan_none"), say("scan_retry"), sep="\n")
        return 1
    choice = 0
    if len(leds) > 1:
        for number, led in enumerate(leds, 1):
            print(f"  {number}) {led['name']}  {led['address']}  {led['rssi']} dBm")
        while True:
            try:
                answer = input(say("scan_choose", count=len(leds)))
            except EOFError:
                print("\n" + say("scan_retry"))
                return 1
            if answer.strip().isdigit() and 1 <= int(answer) <= len(leds):
                choice = int(answer) - 1
                break
    led = leds[choice]
    storage.update_config(led={"address": led["address"], "name": led["name"]})
    print(say("led_selected", **led))
    return 0


def main(arguments: list[str] | None = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):  # Turkish letters and QR blocks on old Windows consoles.
            stream.reconfigure(encoding="utf-8", errors="replace")
    language = i18n.system_language()

    def say(key: str, **values: object) -> str:
        return i18n.text(key, language, **values)

    parser = argparse.ArgumentParser(prog="ledcontroller", description=say("cli_description"))
    parser.add_argument("--version", action="version", version=__version__)
    parser.add_argument("--data", type=Path, default=default_data_dir(), help=argparse.SUPPRESS)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("serve", help=say("help_serve"))
    commands.add_parser("setup", help=say("help_setup"))
    pair_parser = commands.add_parser("pair", help=say("help_pair"))
    pair_parser.add_argument("--host", action="append", default=[], help=say("help_host"))
    commands.add_parser("phones", help=say("help_phones"))
    commands.add_parser("revoke", help=say("help_revoke")).add_argument("id")
    public_parser = commands.add_parser("public", help=say("help_public"))
    public_parser.add_argument("action", choices=("on", "off", "status"), nargs="?", default="status")
    config_parser = commands.add_parser("config", help=say("help_config"))
    config_parser.add_argument("--port", type=int, choices=range(1024, 65536), metavar="1024-65535")
    config_parser.add_argument("--idle-timeout", type=int, choices=range(10, 86401), metavar="10-86400")
    options = parser.parse_args(arguments)
    storage = Storage(options.data)

    if options.command == "serve":
        logging.basicConfig(level=logging.INFO, format="%(levelname)s %(name)s: %(message)s")
        try:
            asyncio.run(serve(storage))
        except (web.GracefulExit, KeyboardInterrupt):
            pass
    elif options.command == "setup":
        return setup(storage, say)
    elif options.command == "pair":
        link = pairing_link(storage, options.host)
        segno.make(link, error="l").terminal(compact=True)
        print(say("pair_scan", minutes=PAIRING_LIFETIME // 60))
        print(f"\n{say('pair_link')}\n{link}")
    elif options.command == "phones":
        for phone in storage.phones():
            print(f"{phone['id']}  {phone['name']}")
        if not storage.phones():
            print(say("phones_none"))
    elif options.command == "revoke":
        removed = storage.revoke(options.id)
        print(say("phone_revoked" if removed else "phone_unknown"))
        return 0 if removed else 1
    elif options.command == "public":
        try:
            if options.action == "on":
                print(say("public_warning"))
                turn_on(storage)
            elif options.action == "off":
                turn_off(storage)
        except PublicError as error:
            print(say(error.code))
            return 1
        address = storage.config["public_address"]
        print(say("public_is_on", address=address) if address else say("public_is_off"))
        if options.action == "on":
            print(say("public_pair_again"))
    elif options.command == "config":
        changes = {"port": options.port, "idle_timeout": options.idle_timeout}
        changes = {key: value for key, value in changes.items() if value is not None}
        if changes:
            storage.update_config(**changes)
        for key, value in storage.config.items():
            print(f"{key}: {value}")
        if "port" in changes:
            print(say("restart_needed"))
            if storage.config["public_address"]:
                print(say("public_port_changed"))
    return 0
