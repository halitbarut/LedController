"""Frames understood by ELK-BLEDOB / ELK-BLEDOM style controllers.

Every frame is 9 bytes: ``7E <len> <command> <5 parameters> EF``. Effects run inside the
LED controller itself; the server only tells it which one to start.
"""

from __future__ import annotations

from dataclasses import dataclass

WRITE_UUID = "0000fff3-0000-1000-8000-00805f9b34fb"
NOTIFY_UUID = "0000fff4-0000-1000-8000-00805f9b34fb"

NAME_PREFIXES = ("ELK-", "ELK_", "ELK~", "LED LIGHT STRIP", "XSL-")


@dataclass(frozen=True)
class Effect:
    id: str
    code: int
    group: str
    colors: tuple[str, ...]


R, G, B, Y, C, M, W = "#FF0000", "#00FF00", "#0000FF", "#FFFF00", "#00FFFF", "#FF00FF", "#FFFFFF"
RGB = (R, G, B)
SEVEN = (R, G, B, Y, C, M, W)

EFFECTS: tuple[Effect, ...] = (
    Effect("jump_3", 0x87, "jump", RGB),
    Effect("jump_7", 0x88, "jump", SEVEN),
    Effect("crossfade_3", 0x89, "crossfade", RGB),
    Effect("crossfade_7", 0x8A, "crossfade", SEVEN),
    Effect("fade_red", 0x8B, "fade", (R,)),
    Effect("fade_green", 0x8C, "fade", (G,)),
    Effect("fade_blue", 0x8D, "fade", (B,)),
    Effect("fade_yellow", 0x8E, "fade", (Y,)),
    Effect("fade_cyan", 0x8F, "fade", (C,)),
    Effect("fade_magenta", 0x90, "fade", (M,)),
    Effect("fade_white", 0x91, "fade", (W,)),
    Effect("crossfade_red_green", 0x92, "crossfade", (R, G)),
    Effect("crossfade_red_blue", 0x93, "crossfade", (R, B)),
    Effect("crossfade_green_blue", 0x94, "crossfade", (G, B)),
    Effect("strobe_7", 0x95, "strobe", SEVEN),
    Effect("strobe_red", 0x96, "strobe", (R,)),
    Effect("strobe_green", 0x97, "strobe", (G,)),
    Effect("strobe_blue", 0x98, "strobe", (B,)),
    Effect("strobe_yellow", 0x99, "strobe", (Y,)),
    Effect("strobe_cyan", 0x9A, "strobe", (C,)),
    Effect("strobe_magenta", 0x9B, "strobe", (M,)),
    Effect("strobe_white", 0x9C, "strobe", (W,)),
)
EFFECTS_BY_ID = {effect.id: effect for effect in EFFECTS}


def is_supported_name(name: str | None) -> bool:
    return bool(name) and name.upper().startswith(NAME_PREFIXES)


def power(on: bool) -> bytes:
    return bytes.fromhex("7e0704ff00010201ef" if on else "7e07040000000201ef")


def color(red: int, green: int, blue: int) -> bytes:
    return bytes((0x7E, 0x07, 0x05, 0x03, red, green, blue, 0x10, 0xEF))


def brightness(percent: int) -> bytes:
    return bytes((0x7E, 0x04, 0x01, percent, 0x01, 0xFF, 0x02, 0x01, 0xEF))


def effect(code: int) -> bytes:
    return bytes((0x7E, 0x07, 0x03, code, 0x03, 0xFF, 0xFF, 0x00, 0xEF))


def speed(percent: int) -> bytes:
    return bytes((0x7E, 0x07, 0x02, percent, 0xFF, 0xFF, 0xFF, 0x00, 0xEF))
