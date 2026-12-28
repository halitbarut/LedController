# LedController

**English** | [Türkçe](README.tr.md)

[![CI](https://github.com/halitbarut/LedController/actions/workflows/ci.yml/badge.svg)](https://github.com/halitbarut/LedController/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/halitbarut/LedController)](https://github.com/halitbarut/LedController/releases/latest)
[![License: MIT](https://img.shields.io/github/license/halitbarut/LedController)](LICENSE)

**Control a cheap Bluetooth LED strip from your Android phone, at home or away, through a server you run yourself.**

These strips normally work only with the manufacturer's app and only while the phone is within Bluetooth range. LedController puts a small Python server near the strip, for example on a Raspberry Pi, and gives you a modern Android app that talks to it securely. There is no cloud service and no account.

https://github.com/user-attachments/assets/c1e5c7a4-e1a2-4839-a4b8-952adb83e940

<p align="center">
  <img src="docs/images/light-en.webp" width="30%" alt="Main screen with server and LED status, power button, brightness and color wheel">
  <img src="docs/images/effects-en.webp" width="30%" alt="Effects screen with favorites and speed control">
  <img src="docs/images/error-en.webp" width="30%" alt="Error message explaining that the server can't be reached, with a Try again button">
</p>

**[Install](#install)** · **[How it works](#how-it-works)** · **[Troubleshooting](#troubleshooting)** · **[API](docs/API.md)** · **[Contributing](CONTRIBUTING.md)**

## Features

- **Full control:** power, color, brightness, and the 22 effects built into the LED controller, with adjustable speed
- **Real feedback:** the server waits for the LED to confirm each command and retries if it doesn't
- **Clear errors:** the app shows server and LED status separately, says what went wrong and offers a retry button
- **Private by design:** only phones you pair with a QR code can control the LED
- **Shares the LED:** the connection is released 2 minutes after you close the app, so other apps can use it (adjustable)
- **Polished app:** Material 3 with your wallpaper colors, light and dark theme, favorite colors and effects
- **Simple setup:** one command installs the server on Linux; everything is available in English and Turkish

## How it works

```mermaid
flowchart TB
    A["Android app<br/>Kotlin, Jetpack Compose"]
    S["Your server<br/>Python, asyncio"]
    L["LED strip<br/>ELK-BLEDOB / BLEDOM"]
    A -- "HTTPS: commands" --> S
    S -. "WebSocket: live status" .-> A
    S -- "Bluetooth LE: command" --> L
    L -. "Echo: received" .-> S
```

When you tap a color, the app sends it to the server over HTTPS. The server connects to the LED if necessary, writes the command and waits for the LED to echo it back. The app shows your choice right away; if the LED never confirms it, the app goes back to the last confirmed state and explains the problem.

### Problems this project solves

| Problem | Solution |
|---|---|
| **"Success" didn't mean the light changed.** The first version could report success even when nothing reached the LED, and the controller doesn't support acknowledged Bluetooth writes. | The controller echoes every command it receives. The server matches that echo to the command, retries when it is missing, and reconnects before the last attempt. |
| **Weak Bluetooth signal.** On a Raspberry Pi, links sometimes dropped while connecting. | Up to five connection attempts with growing pauses and a time limit. |
| **The LED accepts one connection at a time.** Overlapping commands failed, and a permanent connection would lock out other apps. | Commands run one at a time. The app's WebSocket tells the server that someone is using it, and the LED is released when nobody is. |
| **Anyone who knew the old link could switch the light.** | One-time pairing codes, a separate revocable key for each phone, and rate limiting. |
| **Encryption without a domain name.** A home server can't easily get a public certificate. | The server creates its own certificate. Its fingerprint is in the QR code, and the app accepts only that certificate. |

## Tech stack

| Part | Technologies |
|---|---|
| **Android app** | Kotlin, Jetpack Compose, Material 3, ViewModel, Coroutines, OkHttp, kotlinx.serialization, DataStore |
| **Server** | Python, asyncio, aiohttp (REST and WebSocket), Bleak (Bluetooth LE), cryptography |
| **Installation** | Bash and systemd on Linux, PowerShell on Windows |
| **Quality** | pytest, JUnit, Ruff, Android Lint, ShellCheck, GitHub Actions |

The server has 45 automated tests that use a simulated LED, so they need no hardware. CI runs them on Linux and Windows with Python 3.10 and 3.13, and also tests and builds the Android app. The whole system was also tried with a real LED and a Raspberry Pi 5.

```
app/          Android app
server/       Python server and its tests
docs/         API reference and images
install.sh    Linux installer        install.ps1   Windows installer
```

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

By default the server can be reached only from your home network and through a VPN. Neither option below needs an open port on your router.

### With a VPN (safest)

The server stays invisible to the internet, but the VPN must be on whenever you're away. Install [Tailscale](https://tailscale.com/download) on the server and on your phone, sign in with the same account, then run `ledcontroller pair` and scan the code. The code contains both the home and the Tailscale address, and the app uses whichever answers.

If you use another VPN or your own domain name, add its address with `ledcontroller pair --host my.address.example`, or `my.address.example:PORT` if the port differs.

### Without a VPN (optional, off by default)

The server gets a public address through [Tailscale Funnel](https://tailscale.com/kb/1223/funnel). Only the server needs Tailscale, not your phone. This requires version 2.1 or newer of the server and the app.

```bash
ledcontroller public on
ledcontroller pair
```

The first time, Tailscale may ask you to allow Funnel on a web page. At home the app can still use your own network. `ledcontroller public off` closes the address again, and `ledcontroller public` shows whether it is open.

**What this means for security:** anyone on the internet can reach the server's address, but only paired phones can control the LED. Traffic stays encrypted all the way to your server, so Tailscale can't read it. Someone could still try to overload the server, which could make it slow or unreachable from outside for a while. If you don't need this, leave it off.

## Update

To move from 2.0.0 or any later version to the newest one:

1. **Server:** run the [install command](#1-server) again on the same computer. Your settings and paired phones are kept.
2. **App:** download the new APK from [Releases](https://github.com/halitbarut/LedController/releases/latest) and install it over the old one. Don't uninstall the old app, or you'll have to pair again.

You don't need to pair again after updating. The exception is turning on access without a VPN, because your phone has to learn the new address: update both the server and the app first, then run `ledcontroller public on` and `ledcontroller pair`.

`ledcontroller --version` shows the server's version. If you still use version 1, see [Upgrading from version 1](#upgrading-from-version-1).

## Commands

| Command | What it does |
|---|---|
| `ledcontroller pair` | Show a QR code for a new phone |
| `ledcontroller phones` | List paired phones |
| `ledcontroller revoke ID` | Remove a phone |
| `ledcontroller setup` | Search for the LED and select it |
| `ledcontroller public on` / `off` | Turn access without a VPN on or off (off by default) |
| `ledcontroller config` | Show settings; change them with `--idle-timeout SECONDS` or `--port PORT` |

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
- Repeated failed attempts from an address are blocked for a few minutes, without locking out paired phones.
- Connections that don't show a valid key within seconds are closed.
- The server isn't reachable from the internet unless you turn that on.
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
