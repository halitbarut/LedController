# LedController

[English](README.md) | **Türkçe**

[![CI](https://github.com/halitbarut/LedController/actions/workflows/ci.yml/badge.svg)](https://github.com/halitbarut/LedController/actions/workflows/ci.yml)
[![Son sürüm](https://img.shields.io/github/v/release/halitbarut/LedController?label=s%C3%BCr%C3%BCm)](https://github.com/halitbarut/LedController/releases/latest)
[![Lisans: MIT](https://img.shields.io/github/license/halitbarut/LedController?label=lisans)](LICENSE)

**Ucuz bir Bluetooth şerit LED'i evde ya da dışarıdayken, kendi sunucun üzerinden Android telefonundan kontrol et.**

Bu LED'ler normalde yalnızca üreticinin uygulamasıyla ve telefon Bluetooth menzilindeyken çalışır. LedController, LED'in yakınına (örneğin bir Raspberry Pi'ye) küçük bir Python sunucusu kurar ve onunla güvenli biçimde konuşan modern bir Android uygulaması sunar. Bulut hizmeti ya da hesap gerekmez.

https://github.com/user-attachments/assets/1a05de92-2d22-4c39-aed5-37bc810bca5f

<p align="center">
  <img src="docs/images/light-tr.webp" width="30%" alt="Sunucu ve LED durumu, güç butonu, parlaklık ve renk çarkının bulunduğu ana ekran">
  <img src="docs/images/effects-tr.webp" width="30%" alt="Favoriler ve hız ayarının bulunduğu modlar ekranı">
  <img src="docs/images/error-tr.webp" width="30%" alt="Sunucuya ulaşılamadığını açıklayan hata mesajı ve Yeniden dene butonu">
</p>

**[Kurulum](#kurulum)** · **[Nasıl çalışır](#nasıl-çalışır)** · **[Sorun giderme](#sorun-giderme)** · **[API](docs/API.md)** · **[Katkı](CONTRIBUTING.md)**

## Özellikler

- **Tam kontrol:** aç/kapat, renk, parlaklık ve LED kontrolcüsünün kendi 22 modu, ayarlanabilir hızla
- **Gerçek geri bildirim:** sunucu her komutta LED'in onayını bekler, onay gelmezse yeniden dener
- **Anlaşılır hatalar:** uygulama sunucu ve LED durumunu ayrı gösterir, sorunu açıklar ve yeniden dene butonu sunar
- **Sana özel:** LED'i yalnızca QR koduyla eşleştirdiğin telefonlar kontrol edebilir
- **LED'i paylaşır:** uygulamayı kapattıktan 2 dakika sonra bağlantı bırakılır, başka uygulamalar kullanabilir (süre ayarlanabilir)
- **Özenli uygulama:** duvar kâğıdı renklerine uyan Material 3, açık ve koyu tema, favori renkler ve modlar
- **Kolay kurulum:** Linux'ta sunucu tek komutla kurulur; her şey Türkçe ve İngilizce

## Nasıl çalışır

```mermaid
flowchart TB
    A["Android uygulaması<br/>Kotlin, Jetpack Compose"]
    S["Senin sunucun<br/>Python, asyncio"]
    L["Şerit LED<br/>ELK-BLEDOB / BLEDOM"]
    A -- "HTTPS: komutlar" --> S
    S -. "WebSocket: canlı durum" .-> A
    S -- "Bluetooth LE: komut" --> L
    L -. "Yankı: alındı" .-> S
```

Bir renge dokunduğunda uygulama onu HTTPS ile sunucuya gönderir. Sunucu gerekiyorsa LED'e bağlanır, komutu yazar ve LED'in komutu geri yollamasını bekler. Uygulama seçimini hemen gösterir; LED onaylamazsa son onaylanan duruma döner ve sorunu açıklar.

### Projenin çözdüğü sorunlar

| Sorun | Çözüm |
|---|---|
| **"Başarılı" mesajı ışığın değiştiği anlamına gelmiyordu.** İlk sürüm, LED'e hiçbir şey ulaşmasa bile başarı bildirebiliyordu; kontrolcü de onaylı Bluetooth yazmayı desteklemiyor. | Kontrolcü aldığı her komutu geri yollar. Sunucu bu yankıyı komutla eşleştirir, gelmezse yeniden dener ve son denemeden önce bağlantıyı yeniler. |
| **Zayıf Bluetooth sinyali.** Raspberry Pi'de bağlantı bazen kurulurken kopuyordu. | Giderek uzayan aralıklarla ve süre sınırıyla en fazla beş bağlantı denemesi. |
| **LED aynı anda tek bağlantı kabul eder.** Çakışan komutlar başarısız oluyordu, sürekli açık bir bağlantı ise diğer uygulamaları engellerdi. | Komutlar sırayla çalışır. Uygulamanın WebSocket bağlantısı sunucuya birinin onu kullandığını bildirir; kimse kullanmıyorsa LED bırakılır. |
| **Eski linki bilen herkes ışığı kontrol edebiliyordu.** | Tek kullanımlık eşleştirme kodları, her telefona iptal edilebilen ayrı anahtar ve deneme sınırı. |
| **Alan adı olmadan şifreleme.** Ev sunucusuna genel geçerli bir sertifika almak kolay değildir. | Sunucu kendi sertifikasını oluşturur. Parmak izi QR kodunda bulunur ve uygulama yalnızca o sertifikayı kabul eder. |

## Kullanılan teknolojiler

| Bölüm | Teknolojiler |
|---|---|
| **Android uygulaması** | Kotlin, Jetpack Compose, Material 3, ViewModel, Coroutines, OkHttp, kotlinx.serialization, DataStore |
| **Sunucu** | Python, asyncio, aiohttp (REST ve WebSocket), Bleak (Bluetooth LE), cryptography |
| **Kurulum** | Linux'ta Bash ve systemd, Windows'ta PowerShell |
| **Kalite** | pytest, JUnit, Ruff, Android Lint, ShellCheck, GitHub Actions |

Sunucunun, sanal bir LED kullandığı için donanım gerektirmeyen 45 otomatik testi var. CI bunları Linux ve Windows'ta, Python 3.10 ve 3.13 ile çalıştırır; Android uygulamasını da test edip derler. Sistemin tamamı gerçek bir LED ve Raspberry Pi 5 ile de denendi.

```
app/          Android uygulaması
server/       Python sunucusu ve testleri
docs/         API belgesi ve görseller
install.sh    Linux kurulumu         install.ps1   Windows kurulumu
```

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

Varsayılan olarak sunucuya yalnızca ev ağından ve VPN ile ulaşılır. Aşağıdaki iki yolda da router'da port açman gerekmez.

### VPN ile (en güvenlisi)

Sunucu internete hiç görünmez, ama dışarıdayken VPN'in açık olması gerekir. Sunucuya ve telefonuna [Tailscale](https://tailscale.com/download) kurup aynı hesapla giriş yap, ardından `ledcontroller pair` çalıştırıp kodu okut. Kodda hem ev ağının hem Tailscale'in adresi bulunur, uygulama hangisi yanıt verirse onu kullanır.

Başka bir VPN ya da kendi alan adını kullanıyorsan adresini `ledcontroller pair --host adresim.example` ile, port farklıysa `adresim.example:PORT` biçiminde ekle.

### VPN'siz (isteğe bağlı, varsayılan olarak kapalı)

Sunucu, [Tailscale Funnel](https://tailscale.com/kb/1223/funnel) ile internetten erişilebilen bir adres alır. Tailscale telefonda değil, yalnızca sunucuda gerekir. Sunucunun ve uygulamanın 2.1 ya da daha yeni sürümü gerekir.

```bash
ledcontroller public on
ledcontroller pair
```

Tailscale ilk seferde bir web sayfasında Funnel'a izin vermeni isteyebilir. Evdeyken uygulama yine kendi ağını kullanabilir. `ledcontroller public off` adresi yeniden kapatır, `ledcontroller public` açık olup olmadığını gösterir.

**Güvenlik açısından anlamı:** sunucunun adresine internetteki herkes ulaşabilir, ama LED'i yalnızca eşleşmiş telefonlar kontrol edebilir. Trafik sunucuna kadar şifreli kalır, Tailscale okuyamaz. Yine de biri sunucuyu aşırı yüklemeyi deneyebilir; bu durumda sunucu bir süre yavaşlayabilir ya da dışarıdan ulaşılamaz olabilir. İhtiyacın yoksa kapalı bırak.

## Güncelleme

2.0.0 ya da daha yeni bir sürümden en yenisine geçmek için:

1. **Sunucu:** aynı bilgisayarda [kurulum komutunu](#1-sunucu) yeniden çalıştır. Ayarların ve eşleşmiş telefonların korunur.
2. **Uygulama:** yeni APK'yı [Releases](https://github.com/halitbarut/LedController/releases/latest) sayfasından indirip eskisinin üzerine kur. Eski uygulamayı kaldırma, yoksa yeniden eşleştirmen gerekir.

Güncelledikten sonra yeniden eşleştirmen gerekmez. Tek istisna VPN'siz erişimi açmaktır, çünkü telefonunun yeni adresi öğrenmesi gerekir: önce sunucuyu ve uygulamayı güncelle, sonra `ledcontroller public on` ve `ledcontroller pair` komutlarını çalıştır.

`ledcontroller --version` sunucunun sürümünü gösterir. Hâlâ sürüm 1 kullanıyorsan [Sürüm 1'den geçiş](#sürüm-1den-geçiş) bölümüne bak.

## Komutlar

| Komut | Ne yapar |
|---|---|
| `ledcontroller pair` | Yeni telefon için QR kodu gösterir |
| `ledcontroller phones` | Eşleşmiş telefonları listeler |
| `ledcontroller revoke KİMLİK` | Bir telefonu kaldırır |
| `ledcontroller setup` | LED'i arar ve seçer |
| `ledcontroller public on` / `off` | VPN'siz erişimi açar ya da kapatır (varsayılan: kapalı) |
| `ledcontroller config` | Ayarları gösterir; `--idle-timeout SANİYE` ya da `--port PORT` ile değiştirir |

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
- Bir adresten gelen tekrarlı hatalı denemeler birkaç dakika engellenir, eşleşmiş telefonlar bundan etkilenmez.
- Birkaç saniye içinde geçerli bir anahtar göstermeyen bağlantılar kapatılır.
- Sen açmadıkça sunucuya internetten ulaşılamaz.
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
