# Contributing

Issues and pull requests are welcome in English or Turkish. / Issue ve pull request'leri Türkçe ya da İngilizce açabilirsin.

## Server (`server/`)

```bash
cd server
python3 -m venv .venv
.venv/bin/pip install -e ".[dev]"
.venv/bin/pytest
.venv/bin/ruff check . && .venv/bin/ruff format --check .
```

The tests use a simulated LED. To use a real one, run `.venv/bin/ledcontroller setup`, `serve` and `pair`.

| File | Purpose |
|---|---|
| `protocol.py` | Bluetooth frames and the effect list |
| `led.py` | Connecting, confirming commands, releasing the LED |
| `api.py` | HTTPS and WebSocket API |
| `storage.py`, `tls.py` | Settings, paired phones, certificate |
| `cli.py`, `i18n.py` | Command line and translations |

**Your LED isn't supported?** Open an issue with its Bluetooth name, the app it normally uses, and its services and characteristics as shown by an app such as nRF Connect.

## Android app (`app/`)

Open the project in Android Studio, or run `./gradlew testDebugUnitTest lintDebug assembleDebug`.

Every text belongs in both `values/strings.xml` (English) and `values-tr/strings.xml` (Turkish).

## Releasing

1. Update the version in `app/build.gradle.kts`, `server/pyproject.toml` and `server/ledcontroller/__init__.py`.
2. To have the APK signed automatically, add these repository secrets once: `KEYSTORE_BASE64` (output of `base64 -w0 release.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Always use the same key, otherwise existing users can't update.
3. Push a tag such as `v2.0.0`. A draft release is created with the server package, the install scripts and, if the secrets exist, the signed APK. Otherwise add the signed APK by hand. Check it and publish it: the install commands in the README always use the latest published release.
