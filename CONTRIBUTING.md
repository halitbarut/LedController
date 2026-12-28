# Contributing

Issues and pull requests are welcome in English or Turkish. / Issue ve pull request'leri Türkçe ya da İngilizce açabilirsin.

## Ways to help

- **Try it on hardware we haven't tested.** Reports about Windows servers and about LEDs other than `ELK-BLEDOB` are especially useful.
- **Report a bug.** Say which phone, server computer and LED you use and what the app showed. On Linux, add the relevant lines of `journalctl -u ledcontroller -e`.
- **Ask for support for your LED.** Include its Bluetooth name, the app it normally uses, and its services and characteristics as shown by an app such as nRF Connect.

Don't post pairing codes or links: anyone who can reach your server could use one until it expires.

## Making a change

1. Fork the repository and create a branch from `main`.
2. Make the change and add a test for it where possible.
3. Run the checks below for the part you changed.
4. Open a pull request to `main` that explains what changes for the user and how you tested it. CI runs the same checks.

If you change how something is used, update both `README.md` and `README.tr.md`. If you change the server's API, update [docs/API.md](docs/API.md).

## Server (`server/`)

You need Python 3.10 or newer.

```bash
cd server
python3 -m venv .venv
.venv/bin/pip install -e ".[dev]"
.venv/bin/pytest
.venv/bin/ruff check . && .venv/bin/ruff format --check .
```

On Windows, use `.venv\Scripts\` instead of `.venv/bin/`.

The tests use a simulated LED, so you don't need any hardware. To use a real one, run these from the same folder:

```bash
.venv/bin/ledcontroller setup   # find and select the LED
.venv/bin/ledcontroller pair    # show a QR code for the app
.venv/bin/ledcontroller serve   # run the server
```

| File | Purpose |
|---|---|
| `protocol.py` | Bluetooth frames and the effect list |
| `led.py` | Connecting, confirming commands, releasing the LED |
| `api.py` | HTTPS and WebSocket API |
| `gate.py` | Accepting connections and dropping those without a valid key |
| `public.py` | Optional access without a VPN |
| `storage.py`, `tls.py` | Settings, paired phones, certificate |
| `cli.py`, `i18n.py` | Command line and translations |

Server messages belong in `i18n.py` in both languages.

## Android app (`app/`)

Open the project in Android Studio, or use JDK 21 and the Android SDK:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

| Folder or file | Purpose |
|---|---|
| `data/LedApi.kt`, `data/Models.kt` | Talking to the server, certificate check, data types |
| `data/PairingLink.kt`, `data/Preferences.kt` | Reading the QR code, saved settings and favorites |
| `ui/MainViewModel.kt` | App state, live connection, commands |
| `ui/screens/`, `ui/components/`, `ui/theme/` | Screens, shared parts such as the color wheel, colors |

Every text belongs in both `values/strings.xml` (English) and `values-tr/strings.xml` (Turkish).

## Installers

Check `install.sh` with `shellcheck install.sh`. Keep `install.ps1` in plain ASCII with Turkish letters escaped, because Windows PowerShell 5.1 can misread other characters.

To try the Linux installer with your own changes, run `./install.sh` from your clone: it installs the server from that folder instead of downloading it.

## Releasing

For maintainers:

1. Update the version in `app/build.gradle.kts` (`versionName`, and increase `versionCode`), `server/pyproject.toml` and `server/ledcontroller/__init__.py`, and merge that to `main`.
2. To have the APK signed automatically, add these repository secrets once: `KEYSTORE_BASE64` (output of `base64 -w0 release.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Always use the same key, otherwise existing users can't update.
3. Push a tag such as `v2.1.0` from `main`. This creates a draft release with the server package, the install scripts and, if the secrets exist, the signed APK.
4. If the secrets don't exist, add the signed APK by hand.
5. Check the draft and publish it. The install commands in the README always use the latest published release.
