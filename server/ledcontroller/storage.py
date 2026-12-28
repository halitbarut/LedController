"""Small JSON files that hold settings, paired phones and the last sent LED state."""

from __future__ import annotations

import hashlib
import hmac
import json
import os
import secrets
import sys
import tempfile
import time
from pathlib import Path
from typing import Any

DEFAULT_CONFIG: dict[str, Any] = {
    "host": "0.0.0.0",
    "port": 18331,
    "idle_timeout": 120,
    "led": None,
    "public_address": None,  # Set by `ledcontroller public on`.
}
DEFAULT_STATE: dict[str, Any] = {
    "power": None,
    "mode": "color",
    "color": "#FFFFFF",
    "brightness": 100,
    "effect": None,
    "speed": 50,
}
PAIRING_LIFETIME = 600


def default_data_dir() -> Path:
    if custom := os.environ.get("LEDCONTROLLER_DATA"):
        return Path(custom)
    if sys.platform == "win32":
        return Path(os.environ["LOCALAPPDATA"]) / "LedController" / "data"
    return Path(os.environ.get("XDG_DATA_HOME") or Path.home() / ".local/share") / "ledcontroller"


def _digest(secret: str) -> str:
    return hashlib.sha256(secret.encode("utf-8", "surrogatepass")).hexdigest()


class Storage:
    """The CLI and the running server share these files, so they are read again on every use."""

    def __init__(self, directory: Path):
        self.directory = directory
        directory.mkdir(parents=True, exist_ok=True)
        if os.name == "posix":
            directory.chmod(0o700)

    def _read(self, name: str, default: Any) -> Any:
        try:
            return json.loads((self.directory / name).read_text("utf-8"))
        except FileNotFoundError:
            return default

    def _write(self, name: str, value: Any) -> None:
        # Write to a temporary file first, so a power cut cannot leave a half-written file.
        handle, temporary = tempfile.mkstemp(dir=self.directory, prefix=f".{name}-")
        try:
            with os.fdopen(handle, "w", encoding="utf-8") as file:
                if hasattr(os, "geteuid") and os.geteuid() == 0:  # The server must still be able to read it.
                    owner = self.directory.stat()
                    os.fchown(file.fileno(), owner.st_uid, owner.st_gid)
                json.dump(value, file, ensure_ascii=False, indent=2)
                file.flush()
                os.fsync(file.fileno())
            os.replace(temporary, self.directory / name)
        except BaseException:
            Path(temporary).unlink(missing_ok=True)
            raise

    # Settings -----------------------------------------------------------------------------

    @property
    def config(self) -> dict[str, Any]:
        return {**DEFAULT_CONFIG, **self._read("config.json", {})}

    def update_config(self, **changes: Any) -> None:
        self._write("config.json", {**self._read("config.json", {}), **changes})

    @property
    def state(self) -> dict[str, Any]:
        return {**DEFAULT_STATE, **self._read("state.json", {})}

    def save_state(self, state: dict[str, Any]) -> None:
        self._write("state.json", state)

    # Pairing ------------------------------------------------------------------------------

    def create_pairing_code(self) -> str:
        code = secrets.token_urlsafe(16)
        self._write("pairing.json", {"hash": _digest(code), "expires": time.time() + PAIRING_LIFETIME})
        return code

    def pair(self, code: str, phone_name: str) -> str | None:
        """Exchange a one-time code for a permanent token. Only the token's hash is stored."""
        pairing = self._read("pairing.json", None)
        if not pairing or pairing["expires"] < time.time():
            return None
        if not hmac.compare_digest(pairing["hash"], _digest(code)):
            return None
        (self.directory / "pairing.json").unlink(missing_ok=True)
        token = secrets.token_urlsafe(32)
        phone = {
            "id": secrets.token_hex(4),
            "name": phone_name,
            "hash": _digest(token),
            "created": int(time.time()),
        }
        self._write("phones.json", [*self.phones(), phone])
        return token

    def phones(self) -> list[dict[str, Any]]:
        return self._read("phones.json", [])

    def authenticate(self, token: str) -> dict[str, Any] | None:
        digest = _digest(token)
        found = None
        for phone in self.phones():
            if hmac.compare_digest(phone["hash"], digest):
                found = phone
        return found

    def revoke(self, phone_id: str) -> bool:
        phones = self.phones()
        remaining = [phone for phone in phones if phone["id"] != phone_id]
        if len(remaining) == len(phones):
            return False
        self._write("phones.json", remaining)
        return True
