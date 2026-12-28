"""English and Turkish texts for the API and the command line."""

from __future__ import annotations

import locale
import os

LANGUAGES = ("en", "tr")

TEXTS: dict[str, dict[str, str]] = {
    # API errors
    "unauthorized": {
        "en": "This phone is not paired with the server.",
        "tr": "Bu telefon sunucuyla eşleştirilmemiş.",
    },
    "too_many_attempts": {
        "en": "Too many failed attempts. Try again in a few minutes.",
        "tr": "Çok fazla hatalı deneme yapıldı. Birkaç dakika sonra yeniden dene.",
    },
    "pairing_invalid": {
        "en": "The pairing code is wrong, expired or already used. Create a new one.",
        "tr": "Eşleştirme kodu yanlış, süresi dolmuş ya da kullanılmış. Yeni bir kod oluştur.",
    },
    "invalid_request": {"en": "The request is not valid.", "tr": "Geçersiz istek."},
    "not_found": {"en": "Not found.", "tr": "Bulunamadı."},
    "internal_error": {"en": "Unexpected server error.", "tr": "Beklenmeyen sunucu hatası."},
    "led_not_configured": {"en": "No LED has been selected yet.", "tr": "Henüz bir LED seçilmedi."},
    "led_not_found": {
        "en": "The LED was not found. Check its power, its distance to the server, "
        "and that no other phone is connected to it.",
        "tr": "LED bulunamadı. Fişini, sunucuya uzaklığını ve başka bir telefona bağlı olmadığını kontrol et.",
    },
    "led_connection_failed": {
        "en": "The LED was found but the connection failed.",
        "tr": "LED bulundu ama bağlantı kurulamadı.",
    },
    "led_no_reply": {
        "en": "The LED did not confirm the command.",
        "tr": "LED komutu aldığını doğrulamadı.",
    },
    "led_unsupported": {
        "en": "This device is not a supported LED controller.",
        "tr": "Bu cihaz desteklenen bir LED kontrolcüsü değil.",
    },
    "bluetooth_unavailable": {
        "en": "Bluetooth is off or unavailable on the server.",
        "tr": "Sunucuda Bluetooth kapalı ya da kullanılamıyor.",
    },
    # Command line
    "cli_description": {
        "en": "Control a Bluetooth LED strip from your phone.",
        "tr": "Bluetooth şerit LED'ini telefonundan kontrol et.",
    },
    "help_serve": {"en": "run the server", "tr": "sunucuyu çalıştır"},
    "help_setup": {"en": "find and select your LED", "tr": "LED'ini bul ve seç"},
    "help_pair": {"en": "show a QR code to pair a phone", "tr": "telefon eşleştirmek için QR kodu göster"},
    "help_phones": {"en": "list paired phones", "tr": "eşleşmiş telefonları listele"},
    "help_revoke": {"en": "remove a paired phone", "tr": "eşleşmiş bir telefonu kaldır"},
    "help_config": {"en": "show or change settings", "tr": "ayarları göster ya da değiştir"},
    "help_host": {
        "en": "extra address to put in the QR code, as NAME or NAME:PORT (repeatable)",
        "tr": "QR koduna eklenecek adres, AD ya da AD:PORT biçiminde (birden çok kez verilebilir)",
    },
    "help_public": {
        "en": "turn access from the internet without a VPN on or off (off by default)",
        "tr": "internetten VPN'siz erişimi açar ya da kapatır (varsayılan olarak kapalı)",
    },
    "public_warning": {
        "en": "This gives the server an address that anyone on the internet can reach.\n"
        "Only paired phones can control the LED.",
        "tr": "Bu, sunucuya internetteki herkesin ulaşabileceği bir adres verir.\n"
        "LED'i yalnızca eşleşmiş telefonlar kontrol edebilir.",
    },
    "public_is_on": {
        "en": "Access without a VPN is on: {address}",
        "tr": "VPN'siz erişim açık: {address}",
    },
    "public_is_off": {"en": "Access without a VPN is off.", "tr": "VPN'siz erişim kapalı."},
    "public_pair_again": {
        "en": "Phones learn this address when they are paired. Pair yours again with: ledcontroller pair",
        "tr": "Telefonlar bu adresi eşleşirken öğrenir. Telefonunu yeniden eşleştir: ledcontroller pair",
    },
    "public_port_changed": {
        "en": "Then run this to update access without a VPN: ledcontroller public on",
        "tr": "Ardından VPN'siz erişimi güncellemek için çalıştır: ledcontroller public on",
    },
    "public_no_port": {
        "en": "Ports 10000, 8443 and 443 are all in use. Free one of them and try again.",
        "tr": "10000, 8443 ve 443 portlarının hepsi kullanımda. Birini boşaltıp yeniden dene.",
    },
    "public_failed": {
        "en": "Tailscale could not change the setting. Its message is above.",
        "tr": "Tailscale ayarı değiştiremedi. Mesajı yukarıda.",
    },
    "tailscale_missing": {
        "en": "Tailscale is needed for this: https://tailscale.com/download",
        "tr": "Bunun için Tailscale gerekiyor: https://tailscale.com/download",
    },
    "tailscale_not_ready": {
        "en": "Tailscale is not connected. Sign in with: sudo tailscale up",
        "tr": "Tailscale bağlı değil. Giriş yapmak için: sudo tailscale up",
    },
    "scanning": {"en": "Searching for LEDs...", "tr": "LED aranıyor..."},
    "scan_none": {
        "en": "No supported LED found. Make sure it is powered, nearby and not connected to a phone.",
        "tr": "Desteklenen bir LED bulunamadı. Fişe takılı, yakında ve telefona bağlı olmadığından emin ol.",
    },
    "scan_retry": {
        "en": "You can retry with 'ledcontroller setup', or select the LED later in the app.",
        "tr": "'ledcontroller setup' ile yeniden deneyebilir ya da LED'i sonra uygulamadan seçebilirsin.",
    },
    "scan_choose": {"en": "Select your LED [1-{count}]: ", "tr": "LED'ini seç [1-{count}]: "},
    "led_selected": {"en": "Selected: {name} ({address})", "tr": "Seçildi: {name} ({address})"},
    "pair_scan": {
        "en": "Open the LedController app and scan this code. It works once and expires in {minutes} minutes.",
        "tr": "LedController uygulamasını açıp bu kodu okut. Kod bir kez çalışır, süresi {minutes} dakikadır.",
    },
    "pair_link": {
        "en": "No camera? Copy this link into the app:",
        "tr": "Kamera yoksa bu bağlantıyı uygulamaya yapıştır:",
    },
    "phones_none": {"en": "No paired phones.", "tr": "Eşleşmiş telefon yok."},
    "phone_revoked": {"en": "The phone was removed.", "tr": "Telefon kaldırıldı."},
    "phone_unknown": {"en": "No phone has that ID.", "tr": "Bu kimliğe sahip bir telefon yok."},
    "restart_needed": {
        "en": "Saved. Restart the server to apply the change.",
        "tr": "Kaydedildi. Değişikliğin geçerli olması için sunucuyu yeniden başlat.",
    },
}


def text(key: str, language: str = "en", **values: object) -> str:
    entry = TEXTS[key]
    return entry.get(language, entry["en"]).format(**values)


def from_header(header: str | None) -> str:
    """Pick a language from an Accept-Language header."""
    return "tr" if (header or "").strip().lower().startswith("tr") else "en"


def system_language() -> str:
    value = os.environ.get("LEDCONTROLLER_LANG") or os.environ.get("LC_ALL") or os.environ.get("LANG")
    if not value:
        value = locale.getlocale()[0] or ""
    return "tr" if value.lower().startswith(("tr", "turkish")) else "en"
