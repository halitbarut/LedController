# Server API

Base address: `https://SERVER:18331/api/v1`. The certificate is self-signed; compare its SHA-256 fingerprint with the `f` value of the pairing link.

Every request except `health` and `pair` needs `Authorization: Bearer TOKEN`.

| Request | Body | Result |
|---|---|---|
| `GET /health` | | `{"service": "ledcontroller", "api": 1}` |
| `POST /pair` | `{"code", "name"}` | `{"token", "server"}`; the code is the `c` value of the pairing link |
| `GET /status` | | Status |
| `POST /connect` | | Connects to the LED, then returns Status |
| `POST /command` | see below | Status, after the LED confirmed the command |
| `GET /effects` | | List of `{"id", "group", "colors"}` |
| `POST /scan` | | List of `{"address", "name", "rssi"}` |
| `PUT /led` | `{"address", "name"}` | Status |
| `PATCH /settings` | `{"idle_timeout": 10-86400}` | Status |
| `GET /phones` | | List of `{"id", "name", "this_phone"}` |
| `DELETE /phones/ID` | | Removes a phone; `me` is the caller |
| `GET /live` | | WebSocket that sends Status on every change. The LED stays connected while one is open. |

**Command:** any of `power` (true/false), `color` (`"#RRGGBB"`), `brightness` (0-100), `effect` (an effect ID), `speed` (0-100). `color` and `effect` can't be combined, and `"power": false` must be alone. Any other change also turns the light on.

**Status:**

```json
{
  "server": {"name": "raspberrypi", "version": "2.0.0", "idle_timeout": 120},
  "led": {
    "status": "connected",
    "error": null,
    "device": {"address": "BE:00:00:00:00:01", "name": "ELK-BLEDOB"},
    "state": {"power": true, "mode": "effect", "color": "#FFFFFF", "brightness": 100, "effect": "crossfade_7", "speed": 50}
  }
}
```

`led.status` is `not_configured`, `disconnected`, `connecting`, `connected` or `error`. `state` is the last confirmed command, because the LED can't report its own state.

**Errors** look like `{"error": {"code": "led_not_found", "message": "..."}}`. The message is in English or Turkish, depending on `Accept-Language`. The codes are listed in `server/ledcontroller/i18n.py`.
