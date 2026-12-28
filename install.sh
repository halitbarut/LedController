#!/usr/bin/env bash
# LedController server installer for Linux (Raspberry Pi OS, Debian, Ubuntu, Fedora, Arch, openSUSE).
#   Install or update:  ./install.sh
#   Remove:             ./install.sh uninstall
set -euo pipefail

REPOSITORY="halitbarut/LedController"
# Holds only the server, not the Android app.
PACKAGE="${LEDCONTROLLER_PACKAGE:-https://github.com/$REPOSITORY/releases/latest/download/ledcontroller-server.tar.gz}"
APP_DIR=/opt/ledcontroller
DATA_DIR=/var/lib/ledcontroller
SERVICE=/etc/systemd/system/ledcontroller.service
COMMAND=/usr/local/bin/ledcontroller
ACCOUNT=ledcontroller
LANGUAGE="${LEDCONTROLLER_LANG:-${LC_ALL:-${LANG:-en}}}"

say() { # say "English" "Turkish"
    case "$LANGUAGE" in tr*) printf '\n\033[1m%s\033[0m\n' "$2" ;; *) printf '\n\033[1m%s\033[0m\n' "$1" ;; esac
}
fail() { say "$1" "$2" >&2; exit 1; }

if [ "$(id -u)" -eq 0 ]; then
    as_root() { "$@"; }
else
    command -v sudo >/dev/null || fail "Run this script as root, or install sudo." \
        "Bu betiği root olarak çalıştır ya da sudo kur."
    as_root() { sudo "$@"; }
fi

uninstall() {
    if [ -x "$COMMAND" ]; then "$COMMAND" public off >/dev/null 2>&1 || true; fi # Close the public address.
    as_root systemctl disable --now ledcontroller.service 2>/dev/null || true
    as_root rm -rf "$APP_DIR" "$SERVICE" "$COMMAND"
    as_root systemctl daemon-reload
    if [ "${1:-}" = "--purge" ]; then
        as_root rm -rf "$DATA_DIR"
        as_root userdel "$ACCOUNT" 2>/dev/null || true
        say "LedController and all of its data were removed." "LedController ve tüm verileri kaldırıldı."
    else
        say "LedController was removed. Settings were kept in $DATA_DIR (add --purge to delete them too)." \
            "LedController kaldırıldı. Ayarlar $DATA_DIR içinde duruyor (onları da silmek için --purge ekle)."
    fi
}

case "${1:-install}" in
    install) ;;
    uninstall) uninstall "${2:-}"; exit 0 ;;
    *) fail "Usage: install.sh [uninstall [--purge]]" "Kullanım: install.sh [uninstall [--purge]]" ;;
esac

if [ "$(uname -s)" != Linux ] || ! command -v systemctl >/dev/null; then
    fail "This installer needs Linux with systemd." "Bu kurulum için systemd kullanan bir Linux gerekiyor."
fi

say "Installing system packages..." "Sistem paketleri kuruluyor..."
if command -v apt-get >/dev/null; then
    as_root apt-get update -qq
    as_root apt-get install -y -qq python3 python3-venv bluez curl ca-certificates >/dev/null
elif command -v dnf >/dev/null; then
    as_root dnf install -y -q python3 bluez curl
elif command -v pacman >/dev/null; then
    as_root pacman -S --needed --noconfirm python bluez curl
elif command -v zypper >/dev/null; then
    as_root zypper --non-interactive install python3 bluez curl
else
    say "Unknown package manager. Python 3.10+ and BlueZ must already be installed." \
        "Paket yöneticisi tanınmadı. Python 3.10+ ve BlueZ kurulu olmalı."
fi
python3 -c 'import sys; sys.exit(sys.version_info < (3, 10))' ||
    fail "Python 3.10 or newer is required. Update your operating system." \
        "Python 3.10 ya da daha yenisi gerekiyor. İşletim sistemini güncelle."

# Use the files next to this script, or download the server package when the script is piped into bash.
SOURCE=""
if [ -n "${BASH_SOURCE[0]:-}" ] && [ -f "$(dirname "${BASH_SOURCE[0]}")/server/pyproject.toml" ]; then
    SOURCE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
fi
WORK="$(mktemp -d)"
trap 'as_root rm -rf "$WORK"' EXIT
if [ -z "$SOURCE" ]; then
    say "Downloading the server..." "Sunucu indiriliyor..."
    curl -fsSL "$PACKAGE" | tar -xz -C "$WORK" ||
        fail "The server package could not be downloaded: $PACKAGE" "Sunucu paketi indirilemedi: $PACKAGE"
else
    cp -R "$SOURCE/server" "$WORK/server"
fi

say "Installing the server..." "Sunucu kuruluyor..."
as_root systemctl stop ledcontroller.service 2>/dev/null || true
id "$ACCOUNT" >/dev/null 2>&1 ||
    as_root useradd --system --home-dir "$DATA_DIR" --no-create-home --shell /usr/sbin/nologin "$ACCOUNT"
if getent group bluetooth >/dev/null; then as_root usermod -aG bluetooth "$ACCOUNT"; fi
as_root install -d -m 700 -o "$ACCOUNT" -g "$ACCOUNT" "$DATA_DIR"
as_root install -d -m 755 "$APP_DIR"
as_root python3 -m venv --clear "$APP_DIR/venv"
as_root "$APP_DIR/venv/bin/pip" install --quiet --disable-pip-version-check --no-cache-dir "$WORK/server"

as_root tee "$COMMAND" >/dev/null <<WRAPPER
#!/bin/sh
# Runs the command with the same account and data as the service.
cd /
set -- env LEDCONTROLLER_DATA=$DATA_DIR LEDCONTROLLER_LANG="\${LEDCONTROLLER_LANG:-\${LC_ALL:-\$LANG}}" \\
    $APP_DIR/venv/bin/ledcontroller "\$@"
# Only root may change Tailscale's settings.
case " \$* " in *" public on "* | *" public off "*)
    if [ "\$(id -u)" -eq 0 ]; then exec "\$@"; else exec sudo "\$@"; fi ;;
esac
if [ "\$(id -u)" -eq 0 ]; then exec runuser -u $ACCOUNT -- "\$@"; else exec sudo -u $ACCOUNT "\$@"; fi
WRAPPER
as_root chmod 755 "$COMMAND"

as_root tee "$SERVICE" >/dev/null <<UNIT
[Unit]
Description=LedController server
Documentation=https://github.com/$REPOSITORY
After=network-online.target bluetooth.service
Wants=network-online.target bluetooth.service

[Service]
User=$ACCOUNT
Environment=LEDCONTROLLER_DATA=$DATA_DIR
ExecStart=$APP_DIR/venv/bin/ledcontroller serve
Restart=always
RestartSec=5
StateDirectory=ledcontroller
StateDirectoryMode=0700
NoNewPrivileges=yes
ProtectSystem=strict
ProtectHome=yes
PrivateTmp=yes
ProtectKernelTunables=yes
ProtectKernelModules=yes
ProtectControlGroups=yes
RestrictAddressFamilies=AF_UNIX AF_INET AF_INET6
CapabilityBoundingSet=

[Install]
WantedBy=multi-user.target
UNIT
as_root systemctl daemon-reload
as_root systemctl enable --now bluetooth.service 2>/dev/null || true
if command -v rfkill >/dev/null; then as_root rfkill unblock bluetooth || true; fi

# The LED is searched for before the server starts, because a connected LED is invisible to scans.
if ! as_root test -f "$DATA_DIR/config.json"; then
    # With "curl | bash", questions must be answered from the terminal and not from the script itself.
    if { : </dev/tty; } 2>/dev/null; then "$COMMAND" setup </dev/tty || true; else "$COMMAND" setup </dev/null || true; fi
fi

# Another program may use the port, for example version 1 of this project. Move aside if no phone depends on it yet.
port_is_free() { python3 -c 'import socket, sys; socket.create_server(("", int(sys.argv[1]))).close()' "$1" 2>/dev/null; }
PORT="$("$COMMAND" config | sed -n 's/^port: //p')"
if ! port_is_free "$PORT"; then
    if as_root test -s "$DATA_DIR/phones.json"; then
        fail "Port $PORT is used by another program. Stop it and run this script again." \
            "$PORT portunu başka bir program kullanıyor. Onu durdurup bu betiği yeniden çalıştır."
    fi
    BUSY="$PORT"
    until port_is_free "$PORT"; do PORT=$((PORT + 1)); done
    "$COMMAND" config --port "$PORT" >/dev/null
    say "Port $BUSY is in use, so the server will use $PORT." "$BUSY portu dolu, sunucu $PORT portunu kullanacak."
fi

as_root systemctl enable --quiet ledcontroller.service
as_root systemctl restart ledcontroller.service
sleep 2
as_root systemctl is-active --quiet ledcontroller.service ||
    fail "The server did not start. See: journalctl -u ledcontroller" \
        "Sunucu başlamadı. Ayrıntı için: journalctl -u ledcontroller"

say "The server is running and will start with the computer." \
    "Sunucu çalışıyor ve bilgisayar her açıldığında başlayacak."
if command -v ufw >/dev/null && [[ "$(as_root ufw status 2>/dev/null)" == *"Status: active"* ]]; then
    say "Your firewall is on. Allow the app with: sudo ufw allow $PORT/tcp" \
        "Güvenlik duvarın açık. Uygulamaya izin vermek için: sudo ufw allow $PORT/tcp"
fi
if ! as_root test -s "$DATA_DIR/phones.json"; then
    "$COMMAND" pair
fi
say "Pair another phone at any time with: ledcontroller pair" \
    "İstediğin zaman yeni telefon eşleştirmek için: ledcontroller pair"
