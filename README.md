# LedController

**English** | [Türkçe](README.tr.md)

Control a cheap Bluetooth LED strip from your Android phone, at home or away. A small server near the LED (for example a Raspberry Pi) receives commands from the app and passes them on over Bluetooth. There is no cloud service and no account.

```
Android app  ── HTTPS ──>  your server  ── Bluetooth ──>  LED strip
```

## Features

- Power, color, brightness, and the 22 effects built into the LED controller, including 7 colors cross fade
- **Real feedback:** the server waits for the LED to confirm each command and retries if it doesn't
- Clear server and LED status, with an explanation and a retry button when something is wrong
- The LED is released 2 minutes after you close the app, so other apps can use it (adjustable)
- Favorite colors and effects, light and dark theme, Material 3 with your wallpaper colors
- Only phones you pair can control the LED
- English and Turkish

## What you need

- An LED strip whose Bluetooth name starts with `ELK-`, such as `ELK-BLEDOB` or `ELK-BLEDOM`. It is usually used with the Lotus Lantern or LotusLamp X app. Development and testing were done with an `ELK-BLEDOB`.
- A computer with Bluetooth, within range of the LED: a Raspberry Pi or other Linux computer with systemd and Python 3.10+, or Windows 10/11
- A phone with Android 7.0 or newer

## Install

### 1. Server

Close any other app connected to the LED, then run one command on the computer near it.

**Raspberry Pi / Linux**

```bash
curl -fsSL https://github.com/halitbarut/LedController/releases/latest/download/install.sh | bash
```

**Windows** (PowerShell; not yet tested on a real Windows computer, reports are welcome)

```powershell
irm https://github.com/halitbarut/LedController/releases/latest/download/install.ps1 | iex
```

The script downloads only the server (the app is separate), finds your LED, starts the server, makes it start automatically and shows a QR code. On Linux it starts with the computer, on Windows when you sign in.

If you'd rather read the script first, clone the repository and run `./install.sh` or `install.ps1` from there.

### 2. App

Download the APK from [Releases](https://github.com/halitbarut/LedController/releases), install it, and scan the QR code. The code works once and expires after 10 minutes; run `ledcontroller pair` for a new one.

## Use it away from home

Install [Tailscale](https://tailscale.com/download) on the server and on your phone, sign in with the same account, then run `ledcontroller pair` and scan the code. The code contains both the home and the Tailscale address, and the app uses whichever answers. You don't need to open a port on your router, and you shouldn't.

If you use another VPN or your own domain name, add its address with `ledcontroller pair --host my.address.example`.

## Commands

| Command | What it does |
|---|---|
| `ledcontroller pair` | Show a QR code for a new phone |
| `ledcontroller phones` | List paired phones |
| `ledcontroller revoke ID` | Remove a phone |
| `ledcontroller setup` | Search for the LED and select it |
| `ledcontroller config` | Show settings; change them with `--idle-timeout SECONDS` or `--port PORT` |

**Update:** run the install command again. Your settings and paired phones are kept.

**Remove on Linux:**

```bash
curl -fsSL https://github.com/halitbarut/LedController/releases/latest/download/install.sh | bash -s -- uninstall
```

**Remove on Windows:**

```powershell
& ([scriptblock]::Create((irm https://github.com/halitbarut/LedController/releases/latest/download/install.ps1))) -Uninstall
```

Add `--purge` (Linux) or `-Purge` (Windows) to delete your settings too.

## Troubleshooting

| Problem | What to try |
|---|---|
| LED not found | An LED accepts one connection at a time. Close Lotus Lantern and similar apps on every phone, check the plug, and move the server closer. |
| Server can't be reached | Check that the phone is on the same network or that Tailscale is on. If the server has a firewall, allow the port shown by `ledcontroller config` (normally TCP 18331). |
| The app shows the wrong state | The LED can't report its state. The app shows the last confirmed command and can't see changes made with the remote control. |
| Something else | On Linux, read the log with `journalctl -u ledcontroller -e`. |

## Security

- Traffic is encrypted. The QR code carries the fingerprint of the server's certificate, so the app refuses to talk to an impostor.
- Each phone gets its own key, which you can revoke. The server stores only hashes of the keys.
- Repeated failed attempts from an address are blocked for a few minutes.
- On Linux the server runs under its own restricted account.

"Confirmed" means the LED controller received the command. These controllers echo what they receive but have no way to report that the light really changed.

## Upgrading from version 1

Version 2 doesn't use n8n. Install the new server as above; if the old one is still running, the new one chooses another port. When the new app works, stop the old service and delete your n8n workflow so that its public links stop working:

```bash
sudo systemctl disable --now led-api.service
```

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for building and testing, and [docs/API.md](docs/API.md) for the server's API.

The Bluetooth protocol is based on work by [8none1/elk-bledob](https://github.com/8none1/elk-bledob) and [dave-code-ruiz/elkbledom](https://github.com/dave-code-ruiz/elkbledom).

## License

[MIT](LICENSE)
