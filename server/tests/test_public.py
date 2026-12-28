import json
import subprocess
from urllib.parse import parse_qs, urlsplit

import pytest

from ledcontroller import public
from ledcontroller.cli import main, pairing_link


@pytest.fixture
def tailscale(monkeypatch):
    """Behaves like the Tailscale command: remembers which ports are forwarded."""

    class Fake:
        ports = {"443": {"HTTPS": True}}
        state = "Running"
        works = True

    fake = Fake()
    fake.ports = dict(Fake.ports)

    def run(command, **_):
        _, *arguments = command
        output = ""
        if arguments[0] == "status":
            output = json.dumps({"BackendState": fake.state, "Self": {"DNSName": "pi.example.ts.net."}})
        elif arguments[0] == "ip":
            output = "100.64.0.1\n"
        elif arguments[0] == "serve":
            output = json.dumps({"TCP": fake.ports})
        elif not fake.works:
            return subprocess.CompletedProcess(command, 1)
        elif arguments[-1] == "off":
            del fake.ports[arguments[1].removeprefix("--tcp=")]
        else:
            assert arguments[:2] == ["funnel", "--bg"]
            fake.ports[arguments[2].removeprefix("--tcp=")] = {"TCPForward": arguments[3].removeprefix("tcp://")}
        return subprocess.CompletedProcess(command, 0, output, "")

    monkeypatch.setattr(public.shutil, "which", lambda _: "tailscale")
    monkeypatch.setattr(public.subprocess, "run", run)
    monkeypatch.setattr(public, "_is_free", lambda _: True)
    return fake


def hosts(storage):
    return parse_qs(urlsplit(pairing_link(storage, [])).query)["h"][0].split(",")


def test_public_access_is_off_by_default(storage):
    assert storage.config["public_address"] is None
    assert not any(":" in host for host in hosts(storage))


def test_turning_on_and_off(storage, tailscale):
    assert public.turn_on(storage) == "pi.example.ts.net:10000"
    assert tailscale.ports["10000"] == {"TCPForward": f"localhost:{storage.config['port']}"}
    assert hosts(storage)[-1] == "pi.example.ts.net:10000"
    storage.update_config(port=19000)  # Turning it on again follows the new port.
    assert public.turn_on(storage) == "pi.example.ts.net:10000"
    assert tailscale.ports["10000"] == {"TCPForward": "localhost:19000"}
    public.turn_off(storage)
    assert tailscale.ports == {"443": {"HTTPS": True}}
    assert storage.config["public_address"] is None


def test_other_uses_of_funnel_are_left_alone(storage, tailscale):
    tailscale.ports["10000"] = {"HTTPS": True}
    assert public.turn_on(storage) == "pi.example.ts.net:8443"
    public.turn_off(storage)
    tailscale.ports["8443"] = {"HTTPS": True}
    with pytest.raises(public.PublicError, match="public_no_port"):
        public.turn_on(storage)
    assert set(tailscale.ports) == {"443", "8443", "10000"}


def test_nothing_is_saved_when_it_fails(storage, tailscale, tmp_path):
    tailscale.works = False
    assert main(["--data", str(storage.directory), "public", "on"]) == 1
    tailscale.state = "NeedsLogin"
    with pytest.raises(public.PublicError, match="tailscale_not_ready"):
        public.turn_on(storage)
    assert storage.config["public_address"] is None
