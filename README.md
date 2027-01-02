# FujiDeck — Fujifilm USB-C / Wi-Fi Tether, Field Monitor & BLE Recipe Studio

[English](#english) · [Türkçe](#türkçe)

---

<a id="english"></a>
## English

**FujiDeck** turns your Android phone into a **USB-C & Wireless Wi-Fi/Hotspot tethered field monitor**, instant photo-review deck, and **Bluetooth LE (BLE) Film Simulation Recipe Studio (C1–C7)** for **Fujifilm X-T5** and compatible Fujifilm X/GFX cameras. Built in **pure Kotlin & Jetpack Compose** directly on top of the **Android USB Host API**, custom **PTP & Fujifilm PCSS PTP/IP** engine (`ptp-core`), and **Android BluetoothGatt (BLE)** — with zero NDK or `libgphoto2` dependencies.

### Highlights

#### USB-C, Wi-Fi & Phone Hotspot Tethering (`Tether` Tab)
- **USB-C & Wireless PCSS PTP/IP:** Hardware-verified on a real **Fujifilm X-T5** over both **USB-C** (`USB TETHER SHOOTING AUTO`) and **Wi-Fi** (`WIRELESS TETHER SHOOTING FIXED`) using Fujifilm's native **PCSS discovery & wake-up protocol** (`UDP 51562 DISCOVERY` → `TCP 51560 NOTIFY` → `TCP 15740` single-socket PTP/IP).
- **No-Router Field Mode (Phone Hotspot):** Automatically falls back to your phone's Personal Hotspot AP interface (`ap0` / `swlan0` / `wlan1`) when no client Wi-Fi network is available, letting you tether wirelessly outdoors with zero extra hardware.
- **Instant Still Transfer (`JPEG`, `RAF`, `RAW+JPEG`):** Captured photos are downloaded with higher priority than live view frames as soon as the shutter fires, with an optional **Wi-Fi JPEG-only** toggle so large `.RAF` files stay on the SD card for fast wireless transfers.
- **Live View Streaming:** Real-time FPS and latency (`ms`) telemetry, plus single-tap HUD show/hide.
- **Atomic `MediaStore` Writes & SD Card Safety:** Photos are saved to `Pictures/FujiDeck` (or your chosen session subfolder) using `IS_PENDING=1`, `fd.sync()`, and byte-size verification. FujiDeck never sends delete or format commands to your SD card; only verified temporary tether buffer objects (`0x10000001`) and live view frames (`0x80000001`) are cleared.
- **Memory-Bounded Gallery:** Uses `320px` thumbnails in the gallery strip and keeps `2048px` previews for the most recent 12 shots to prevent `OutOfMemoryError` on long studio sessions, reloading older shots on demand from `MediaStore`.

#### Integrated Fujifilm Recipe Studio (`BLE Slot`, `Tariflerim`, `Kütüphane`, `Editör` Tabs)
- **Direct Bluetooth LE (BLE) C1–C7 Management (`BLE Slot`):** Scan and connect directly to your X-T5 over BLE, read all **C1–C7** custom slots from the camera, write recipes with a field-level **Diff preview**, and **back up & restore** complete C1–C7 camera snapshots.
- **Analog-Dial Recipe Editor (`Editör`):** All 20 native X-T5 Film Simulations (`PROVIA`, `Velvia`, `ASTIA`, `Classic Chrome`, `REALA ACE`, `Classic Neg.`, `Nostalgic Neg.`, `ETERNA`, `ACROS`, etc.), Grain, Color Chrome / FX Blue, Smooth Skin, Dynamic Range / D-Range Priority, Highlight/Shadow Tone, Color, Sharpness, High ISO NR, Clarity, and an interactive **2D touch WB Shift (R/B)** grid.
- **My Recipes & Folders (`Tariflerim`):** Search, film-simulation & favorite filters, **C1–C7 Recipe Folders** (apply a 7-slot loadout in one tap), **Text Import** (FujiXWeekly / plain notes), **Photo EXIF MakerNote Import** (JPEG & RAF), **JSON Import/Export**, and **1080×1350 PNG Share Cards**.
- **Curated X-T5 Recipe Library (`Kütüphane`):** Built-in classic film recipes with color swatches, one-tap copy to *My Recipes*, or open in Editor.

#### Studio Monitor & Review Tools
- **Smooth Zoom & Pan:** Pinch-to-zoom (`1x–6x` on photos, `1x–4x` on live view), centroid-aware double-tap zoom, bounded panning, and one-tap `100% (1:1)` / Fit-Fill toggle.
- **Live View Overlays & Cinema Tools:** Rule-of-Thirds Grid, Aspect Guides (`16:9`, `4:5`, `1:1`, `2.35:1`), Real-Time Luma Histogram, Zebra Warnings, False Color (`IRE`), Focus Peaking, Monochrome Preview, Horizontal Mirror, Ghost Overlay, `.cube` 3D LUT preview, Audio Level Meter, and RTMP Live Streaming.
- **Bottom-Center EXIF & Film Simulation Pill:** Displays focal length, aperture, shutter speed, ISO, and **Fujifilm Film Simulation** parsed from MakerNote.
- **Culling & Comparison:** Star rating (`★`), starred-only filter, and synchronized side-by-side / top-bottom comparison mode.
- **Field Comfort:** Keep screen on (`keepScreenOn`), one-tap max brightness, Dark / Light / System theme synced across both Tether and Recipe Studio screens.

### Camera Setup

#### USB-C Tether
1. **NETWORK/USB SETTING → CONNECTION MODE:** `USB TETHER SHOOTING AUTO`
2. **USB POWER SUPPLY / COMM SETTING:** Power Off, Comm On (or Auto)
3. **POWER MANAGEMENT → AUTO POWER OFF:** `OFF`
4. Connect with a **data-capable USB-C cable** and tap **Connect** on the `Tether` tab.

#### Wi-Fi / Phone Hotspot Wireless Tether
1. **NETWORK/USB SETTING → NETWORK SETTING → ACCESS POINT SETTING:** Connect the camera to the same Wi-Fi router as your phone, **or** to your phone's **Personal Hotspot** (5 GHz recommended for outdoor shoots).
2. **NETWORK/USB SETTING → CONNECTION MODE:** `WIRELESS TETHER SHOOTING FIXED`
3. In FujiDeck's `Tether` tab → switch to **`Wi-Fi (Beta)`** → tap **`Ağda Tara`** (automatically wakes up and detects `X-T5` on port `15740`) → tap **`Wi-Fi Tether Başlat`**.

#### Bluetooth LE Recipe Slots (C1–C7)
1. Enable **Bluetooth** on the X-T5 (`NETWORK/USB SETTING → BLUETOOTH/SMARTPHONE SETTING`).
2. Open the **`BLE Slot`** tab in FujiDeck, grant Bluetooth permission, scan & connect to your X-T5 to read/write/backup C1–C7 slots.

### Architecture

```text
FujiDeck/
├── ptp-core/                          # Pure Kotlin/JVM PTP & Fujifilm PCSS PTP/IP engine
│   ├── src/main/kotlin/.../ptp/       # PtpSession, PtpIpSession (PCSS + ISO 15740), FujiSession, FujiTetherEngine
│   └── src/test/kotlin/.../ptp/       # JVM unit tests with fake USB & PTP/IP transports
├── app/                               # Android / Jetpack Compose app (minSdk 30, targetSdk 35)
│   ├── src/main/kotlin/.../
│   │   ├── MainActivity.kt            # USB/BLE permissions, bottom navigation (Tether + Recipe Studio)
│   │   ├── data/                      # MediaStorePhotoRepository (EXIF + MakerNote), TetherSettings
│   │   ├── usb/                       # AndroidUsbPtpTransport, UsbDeviceFinder, SimulatedFujiTransport
│   │   ├── wifi/                      # AndroidPtpIpTransport (Wi-Fi + Hotspot), WifiCameraDiscovery (PCSS 51562/51560)
│   │   ├── recipe/                    # Integrated Recipe Studio (BLE C1–C7 sync, Editor, Library, Folders, EXIF/Text/JSON import, Share Cards)
│   │   ├── service/                   # TetherForegroundService (USB & Wi-Fi session lifecycle)
│   │   ├── discovery/                 # DiscoveryLogger, CrashLogger
│   │   └── ui/                        # TetherScreen, LiveViewAnalyzer, CinemaTools, Lut3D, Theme
│   └── proguard-rules.pro             # R8/ProGuard release rules
└── THIRD_PARTY_NOTICES.md             # Open-source reference notices
```

### Build, Test & Release Signing

- **Prerequisites:** JDK 17, Android SDK Platform 35 (`ANDROID_HOME` configured)
- **Run Tests:** `.\gradlew.bat :ptp-core:test :app:testDebugUnitTest`
- **Debug APK:** `.\gradlew.bat :app:assembleDebug`
- **Signed Release APK (R8 + Resource Shrinking):** Create `signing.properties` in the project root (git-ignored along with `.signing/`):
  ```properties
  storeFile=.signing/xt5tether.p12
  storePassword=YOUR_PASSWORD
  keyAlias=xt5tether
  keyPassword=YOUR_PASSWORD
  ```
  Then run `.\gradlew.bat :app:assembleRelease` → output at `app/build/outputs/apk/release/FujiDeck.apk`.

---

<a id="türkçe"></a>
## Türkçe

**FujiDeck**, Fujifilm **X-T5** ve uyumlu X/GFX serisi fotoğraf makinelerini **USB-C** veya **kablosuz Wi-Fi / Telefon Hotspot** üzerinden Android telefona bağlayan stüdyo/saha monitörü + anlık fotoğraf aktarım uygulaması ve aynı zamanda **Bluetooth LE (BLE) Film Simülasyonu Tarif Stüdyosu (C1–C7)** paketidir.

NDK veya `libgphoto2` derlemesi kullanmadan tamamen **saf Kotlin & Jetpack Compose** ile **Android USB Host API**, özel **PTP / Fujifilm PCSS PTP/IP** motoru (`ptp-core`) ve **Android BluetoothGatt (BLE)** üzerinde çalışır.

### Öne Çıkan Özellikler

#### USB-C, Wi-Fi & Telefon Hotspot Tether (`Tether` Sekmesi)
- **USB-C ve Kablosuz PCSS PTP/IP:** Gerçek **Fujifilm X-T5** üzerinde hem **USB-C** (`USB TETHER SHOOTING AUTO`) hem **Wi-Fi** (`WIRELESS TETHER SHOOTING FIXED`) ile doğrulanmıştır. Fujifilm'in yerel **PCSS keşif/uyandırma protokolünü** (`UDP 51562 DISCOVERY` → `TCP 51560 NOTIFY` → `TCP 15740` tek soket PTP/IP) otomatik çalıştırır.
- **Router'sız Dış Çekim (Telefon Hotspot Desteği):** Aktif Wi-Fi ağı olmadığında telefonun kendi Kişisel Erişim Noktası (`ap0` / `swlan0` / `wlan1`) arayüzünü otomatik algılar; dışarıda ek donanım olmadan kablosuz tether yapılabilir.
- **Anlık Çekim Aktarımı (`JPEG`, `RAF`, `RAW+JPEG`):** Deklanşöre basıldığında çekilen kareler canlı görüntüden öncelikli olarak telefona aktarılır; kablosuzda hız için **`Wi-Fi'da yalnızca JPEG indir`** seçeneği bulunur.
- **Canlı İzleme (`Live View`):** Gerçek zamanlı FPS ve gecikme (`ms`) göstergesi, ekrana tek dokunuşla HUD gizleme/gösterme.
- **Güvenli `MediaStore` Kayıt & SD Kart Koruması:** Dosyalar `Pictures/FujiDeck` içine `IS_PENDING=1` + `fd.sync()` + boyut doğrulaması ile yazılır. SD karttaki dosyalara silme/biçimlendirme komutu gönderilmez.
- **Bellek Koruması:** Uzun çekim seanslarında OOM oluşmaması için galeride küçük önizlemeler (`320px`), aktif son 12 karede yüksek çözünürlüklü önizleme (`2048px`) tutulur.

#### Entegre Fujifilm Tarif Stüdyosu (`BLE Slot`, `Tariflerim`, `Kütüphane`, `Editör` Sekmeleri)
- **Doğrudan Bluetooth LE (BLE) C1–C7 Yönetimi (`BLE Slot`):** X-T5'e doğrudan Bluetooth LE ile bağlanıp kamera üzerindeki **C1–C7** slotlarını okuma, alan bazlı **fark önizlemesi (Diff)** ile tek dokunuşla yazma, tam **C1–C7 yedekleme ve geri yükleme** yapma.
- **Analog Kadran Hissi Veren Editör (`Editör`):** 20 yerel X-T5 Film Simülasyonu (`PROVIA`, `Velvia`, `ASTIA`, `Classic Chrome`, `REALA ACE`, `Classic Neg.`, `Nostalgic Neg.`, `ETERNA`, `ACROS` vb.), Grain, Color Chrome / FX Blue, Smooth Skin, Dynamic Range / D-Range Priority, Highlight/Shadow, Color, Sharpness, High ISO NR, Clarity ve **2D dokunmatik Beyaz Dengesi Kaydırma (WB Shift R/B)** grafiği.
- **Tariflerim ve Klasörler (`Tariflerim`):** Arama, film simülasyonu ve favori filtresi, **C1–C7 Tarif Klasörleri** (7 slotluk seti tek dokunuşla kameraya yükleme), **Metinden İçe Aktarma** (FujiXWeekly / düz metin), **Fotoğraftan (JPEG/RAF EXIF MakerNote) İçe Aktarma**, **JSON İçe/Dışa Aktarma** ve **1080×1350 PNG Paylaşım Kartı** oluşturma.
- **Küratörlü X-T5 Tarif Kütüphanesi (`Kütüphane`):** Renk paleti önizlemeli hazır klasik tarifler; tek dokunuşla *Tariflerime Ekle* veya *Kopyalayıp Düzenle*.

#### Profesyonel Stüdyo Monitörü & Çekim Araçları
- **Etkileşimli Yakınlaştırma (`Zoom & Pan`):** Canlı görüntü (`1x–4x`) ve fotoğraflarda (`1x–6x`) pinch-to-zoom, çift dokunma ve `%100 (1:1)` / Sığdır-Doldur geçişi.
- **Canlı Analiz & Sinema Araçları:** 3x3 Izgara, Çerçeve Oranı Maskeleri (`16:9`, `4:5`, `1:1`, `2.35:1`), Canlı Luma Histogramı, Zebra, False Color (`IRE`), Focus Peaking, Monokrom, Yatay Aynala, Hayalet Bindirme (`Ghost`), `.cube` 3D LUT önizleme, Ses Seviyesi Göstergesi ve RTMP Canlı Yayın.
- **Alt-Orta EXIF & Film Simulation Rozeti:** Odak uzaklığı, diyafram, enstantane, ISO ve Fujifilm MakerNote'tan okunan **Film Simulation** bilgisi.
- **Seçki (`Culling`) ve Karşılaştırma:** `★` yıldızlama, favori filtresi ve senkronize yan yana / alt alta karşılaştırma.
- **Saha Konforu:** Ekranı açık tutma, tek dokunuşla maksimum parlaklık ve Tether + Tarif Stüdyosu genelinde senkron Karanlık / Açık / Sistem teması.

### Kurulum ve Kamera Hazırlığı

#### USB-C Tether
1. **AĞ/USB AYARI → BAĞLANTI MODU:** `USB TETHER SHOOTING AUTO`
2. **USB GÜÇ/İLETİŞİM:** Güç Kapalı, İletişim Açık (veya Otomatik)
3. **GÜÇ YÖNETİMİ → OTOMATİK KAPANMA:** `KAPALI`
4. Veri aktarımını destekleyen **USB-C kablosu** ile bağlayıp `Tether` sekmesinden bağlanın.

#### Kablosuz Wi-Fi veya Telefon Hotspot Tether
1. **AĞ/USB AYARI → AĞ AYARI → ERİŞİM NOKTASI AYARI:** Kamerayı telefonla aynı Wi-Fi ağına **veya** dış çekimde telefonunuzun kendi **Kişisel Erişim Noktası (Hotspot)** ağına (tercihen 5 GHz) bağlayın.
2. **AĞ/USB AYARI → BAĞLANTI MODU:** `WIRELESS TETHER SHOOTING FIXED`
3. FujiDeck → **`Tether`** → **`Wi-Fi (Beta)`** → **`Ağda Tara`** (X-T5'i port `15740` üzerinden otomatik uyandırıp bulur) → **`Wi-Fi Tether Başlat`**.

#### Bluetooth LE Tarif Slotları (C1–C7)
1. Kamerada **Bluetooth** bağlantısını açın (`AĞ/USB AYARI → BLUETOOTH/AKILLI TELEFON AYARI`).
2. FujiDeck alt menüsünden **`BLE Slot`** sekmesine geçip Bluetooth iznini verin, X-T5'i tarayıp bağlanın; C1–C7 slotlarını okuyup yazabilir ve yedekleyebilirsiniz.

### Derleme, Test ve Release İmzalama

- **Gereksinimler:** JDK 17, Android SDK Platform 35 (`ANDROID_HOME` ayarlı olmalı)
- **Testleri Çalıştırma:** `.\gradlew.bat :ptp-core:test :app:testDebugUnitTest`
- **Debug APK:** `.\gradlew.bat :app:assembleDebug`
- **İmzalı Release APK (R8 + Resource Shrinking):** Proje kök dizininde `signing.properties` dosyasını oluşturun (`.signing/` ile birlikte `.gitignore` kapsamındadır) ve `.\gradlew.bat :app:assembleRelease` komutunu çalıştırın → çıktı: `app/build/outputs/apk/release/FujiDeck.apk`.

---

## Notices / Bildirimler

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for protocol reference attributions. This project is not affiliated with or endorsed by Fujifilm Corporation.
