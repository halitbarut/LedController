# LedController

[English](README.md) | **Türkçe**

Ucuz bir Bluetooth şerit LED'i evde ya da dışarıdayken Android telefonundan kontrol et. LED'in yakınındaki küçük bir sunucu (örneğin bir Raspberry Pi) uygulamadan gelen komutları Bluetooth ile LED'e iletir. Bulut hizmeti ya da hesap gerekmez.

```
Android uygulaması  ── HTTPS ──>  senin sunucun  ── Bluetooth ──>  şerit LED
```

## Özellikler

- Aç/kapat, renk, parlaklık ve LED kontrolcüsünün kendi 22 modu (7 renk yumuşak geçiş / 7 colors cross fade dahil)
- **Gerçek geri bildirim:** sunucu her komutta LED'in onayını bekler, onay gelmezse yeniden dener
- Sunucu ve LED durumu açıkça görünür; sorun olursa nedeni ve yeniden dene butonu çıkar
- Uygulamayı kapattıktan 2 dakika sonra LED bırakılır, başka uygulamalar kullanabilir (süre ayarlanabilir)
- Favori renkler ve modlar, açık ve koyu tema, duvar kâğıdı renklerine uyan Material 3
- LED'i yalnızca eşleştirdiğin telefonlar kontrol edebilir
- Türkçe ve İngilizce

## Gerekenler

- Bluetooth adı `ELK-` ile başlayan bir şerit LED, örneğin `ELK-BLEDOB` ya da `ELK-BLEDOM`. Bunlar genelde Lotus Lantern ya da LotusLamp X uygulamasıyla kullanılır. Geliştirme ve testler `ELK-BLEDOB` ile yapıldı.
- LED'in menzilinde, Bluetooth'u olan bir bilgisayar: Raspberry Pi ya da systemd ve Python 3.10+ bulunan başka bir Linux, veya Windows 10/11
- Android 7.0 ya da daha yeni bir telefon

## Kurulum

### 1. Sunucu

LED'e bağlı diğer uygulamaları kapat, sonra LED'in yakınındaki bilgisayarda tek komut çalıştır.

**Raspberry Pi / Linux**

```bash
curl -fsSL https://github.com/halitbarut/LedController/releases/latest/download/install.sh | bash
```

**Windows** (PowerShell; henüz gerçek bir Windows bilgisayarda denenmedi, geri bildirimini bekleriz)

```powershell
irm https://github.com/halitbarut/LedController/releases/latest/download/install.ps1 | iex
```

Betik yalnızca sunucuyu indirir (uygulama ayrıdır), LED'ini bulur, sunucuyu başlatır, kendiliğinden başlayacak şekilde ayarlar ve bir QR kodu gösterir. Sunucu Linux'ta bilgisayarla, Windows'ta oturum açtığında başlar.

Betiği önce okumak istersen depoyu klonlayıp içindeki `./install.sh` ya da `install.ps1` dosyasını çalıştırabilirsin.

### 2. Uygulama

APK'yı [Releases](https://github.com/halitbarut/LedController/releases) sayfasından indirip kur ve QR kodunu okut. Kod bir kez çalışır ve 10 dakika geçerlidir; yenisi için `ledcontroller pair` komutunu çalıştır.

## Ev dışından kullanım

Sunucuya ve telefonuna [Tailscale](https://tailscale.com/download) kurup aynı hesapla giriş yap, ardından `ledcontroller pair` çalıştırıp kodu okut. Kodda hem ev ağının hem Tailscale'in adresi bulunur, uygulama hangisi yanıt verirse onu kullanır. Router'da port açman gerekmez, açma da.

Başka bir VPN ya da kendi alan adını kullanıyorsan adresini `ledcontroller pair --host adresim.example` ile ekle.

## Komutlar

| Komut | Ne yapar |
|---|---|
| `ledcontroller pair` | Yeni telefon için QR kodu gösterir |
| `ledcontroller phones` | Eşleşmiş telefonları listeler |
| `ledcontroller revoke KİMLİK` | Bir telefonu kaldırır |
| `ledcontroller setup` | LED'i arar ve seçer |
| `ledcontroller config` | Ayarları gösterir; `--idle-timeout SANİYE` ya da `--port PORT` ile değiştirir |

**Güncelleme:** kurulum komutunu yeniden çalıştır. Ayarların ve eşleşmiş telefonların korunur.

**Linux'tan kaldırma:**

```bash
curl -fsSL https://github.com/halitbarut/LedController/releases/latest/download/install.sh | bash -s -- uninstall
```

**Windows'tan kaldırma:**

```powershell
& ([scriptblock]::Create((irm https://github.com/halitbarut/LedController/releases/latest/download/install.ps1))) -Uninstall
```

Ayarları da silmek için `--purge` (Linux) ya da `-Purge` (Windows) ekle.

## Sorun giderme

| Sorun | Ne yapmalı |
|---|---|
| LED bulunamıyor | LED aynı anda tek bağlantı kabul eder. Bütün telefonlarda Lotus Lantern ve benzeri uygulamaları kapat, fişi kontrol et, sunucuyu yaklaştır. |
| Sunucuya ulaşılamıyor | Telefonun aynı ağda ya da Tailscale'in açık olduğunu kontrol et. Sunucuda güvenlik duvarı varsa `ledcontroller config` ile görünen porta (normalde TCP 18331) izin ver. |
| Uygulama yanlış durum gösteriyor | LED durumunu bildiremez. Uygulama onaylanan son komutu gösterir, kumandayla yapılan değişikliği göremez. |
| Başka bir sorun | Linux'ta günlüğü `journalctl -u ledcontroller -e` ile oku. |

## Güvenlik

- Trafik şifrelidir. QR kodu sunucu sertifikasının parmak izini taşır; uygulama sahte bir sunucuyla konuşmaz.
- Her telefonun iptal edebileceğin kendi anahtarı vardır. Sunucu anahtarların yalnızca özetini saklar.
- Bir adresten gelen tekrarlı hatalı denemeler birkaç dakika engellenir.
- Sunucu Linux'ta yetkileri kısıtlı, kendine ait bir hesapla çalışır.

"Onaylandı", LED kontrolcüsünün komutu aldığı anlamına gelir. Bu kontrolcüler aldıkları komutu geri yollar ama ışığın gerçekten değiştiğini bildiremez.

## Sürüm 1'den geçiş

Sürüm 2, n8n kullanmaz. Yeni sunucuyu yukarıdaki gibi kur; eskisi hâlâ çalışıyorsa yenisi başka bir port seçer. Yeni uygulama çalışınca eski servisi durdur ve herkese açık bağlantıları kapanması için n8n workflow'unu sil:

```bash
sudo systemctl disable --now led-api.service
```

## Katkı

Derleme ve test için [CONTRIBUTING.md](CONTRIBUTING.md), sunucu API'si için [docs/API.md](docs/API.md) dosyasına bak (İngilizce).

Bluetooth protokolü [8none1/elk-bledob](https://github.com/8none1/elk-bledob) ve [dave-code-ruiz/elkbledom](https://github.com/dave-code-ruiz/elkbledom) projelerinin çalışmalarına dayanır.

## Lisans

[MIT](LICENSE)
