"""Optional access from the internet without a VPN on the phone, through Tailscale Funnel. Off by default.

Funnel passes the encrypted traffic on unchanged, so the phone still checks this server's own certificate.
"""

from __future__ import annotations

import json
import shutil
import socket
import subprocess
from typing import Any

from .storage import Storage

# The ports Funnel offers. 443 comes last, because websites usually need it.
PORTS = (10000, 8443, 443)


class PublicError(Exception):
    def __init__(self, code: str):
        super().__init__(code)
        self.code = code


def _tailscale() -> str:
    if path := shutil.which("tailscale"):
        return path
    raise PublicError("tailscale_missing")


def _read(*arguments: str) -> dict[str, Any]:
    try:
        result = subprocess.run([_tailscale(), *arguments, "--json"], capture_output=True, text=True, timeout=10)
        return json.loads(result.stdout or "{}") or {}
    except (OSError, ValueError, subprocess.TimeoutExpired) as error:
        raise PublicError("tailscale_not_ready") from error


def _run(*arguments: str) -> bool:
    # The output is shown, because Tailscale may ask the user to allow Funnel on a web page.
    return subprocess.run([_tailscale(), "funnel", *arguments]).returncode == 0


def _is_free(port: int) -> bool:
    try:
        socket.create_server(("", port)).close()
        return True
    except OSError:
        return False


def turn_on(storage: Storage) -> str:
    status = _read("status")
    name = status.get("Self", {}).get("DNSName", "").rstrip(".")
    if status.get("BackendState") != "Running" or not name:
        raise PublicError("tailscale_not_ready")
    target = f"localhost:{storage.config['port']}"
    used = {int(port): entry for port, entry in (_read("serve", "status").get("TCP") or {}).items()}
    previous = storage.config["public_address"]
    port = int(previous.rpartition(":")[2]) if previous else 0
    if used.get(port, {}).get("TCPForward") is None:  # Never replace something else that uses Funnel.
        port = next((port for port in PORTS if port not in used and _is_free(port)), 0)
    if not port:
        raise PublicError("public_no_port")
    if not _run("--bg", f"--tcp={port}", f"tcp://{target}"):
        raise PublicError("public_failed")
    address = f"{name}:{port}"
    storage.update_config(public_address=address)
    return address


def turn_off(storage: Storage) -> None:
    address = storage.config["public_address"]
    if address is None:
        return
    port = address.rpartition(":")[2]
    in_use = (_read("serve", "status").get("TCP") or {}).get(port, {}).get("TCPForward")
    if in_use and not _run(f"--tcp={port}", "off"):
        raise PublicError("public_failed")
    storage.update_config(public_address=None)
