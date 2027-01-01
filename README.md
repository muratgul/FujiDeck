# FujiDeck — Fujifilm USB-C Tether & Field Monitor

[English](#english) · [Türkçe](#türkçe)

---

## Screenshots / Ekran Görüntüleri

| Live View (Portrait) / Canlı İzleme (Dikey) | Photo Review (`RAW+JPG`) / Fotoğraf İnceleme | Live View (Landscape) / Canlı İzleme (Yatay) |
| :---: | :---: | :---: |
| ![Portrait Live View](docs/screenshots/01-portrait-live-view.png) | ![Photo Review](docs/screenshots/03-photo-review-portrait.png) | ![Landscape Live View](docs/screenshots/02-live-view-landscape.jpg) |

---

<a id="english"></a>
## English

**FujiDeck** turns your Android phone into a USB-C tethered field monitor and instant photo-review deck for **Fujifilm X-T5** and compatible Fujifilm X/GFX cameras. Built in **pure Kotlin & Jetpack Compose** directly on top of the **Android USB Host API** and a custom PTP engine (`ptp-core`) — with zero NDK or `libgphoto2` dependencies.

### Highlights

#### USB/PTP Tethering & Data Safety
- **Instant Still Transfer (`JPEG`, `RAF`, `RAW+JPEG`):** Captured photos are downloaded with higher priority than live view frames as soon as the shutter fires.
- **Live View Streaming:** Real-time FPS and latency (`ms`) telemetry, plus single-tap HUD show/hide.
- **Atomic `MediaStore` Writes:** Photos are saved to `Pictures/FujiDeck` (or your chosen session subfolder) using `IS_PENDING=1`, `fd.sync()`, and byte-size verification so partial files never appear in the gallery on cable disconnect. (`.RAF` files fall back to `Documents/FujiDeck` on devices that restrict custom RAW MIME types in `MediaStore.Images`.)
- **SD Card Safe:** FujiDeck never sends delete or format commands to your SD card; only verified temporary tether buffer objects (`0x10000001`) and live view frames (`0x80000001`) are cleared.
- **Graceful Disconnect & Friendly Warnings:** Turning off the camera or unplugging USB cleanly stops the foreground service and returns to the connection screen with clear status messages, plus a confirmation dialog before closing an active session.
- **Memory-Bounded Gallery:** Uses `320px` thumbnails in the gallery strip and keeps `2048px` previews for the most recent 12 shots to prevent `OutOfMemoryError` on long studio sessions, reloading older shots on demand from `MediaStore`.

#### Studio Monitor & Review Tools
- **Smooth Zoom & Pan:** Pinch-to-zoom (`1x–6x` on photos, `1x–4x` on live view), centroid-aware double-tap zoom, bounded panning, and one-tap `100% (1:1)` / Fit-Fill toggle.
- **Live View Overlays:**
  - **Rule-of-Thirds Grid** and **Frame Aspect Guides** (`16:9`, `4:5`, `1:1`, `2.35:1`)
  - **Real-Time Luma Histogram** (32-bin)
  - **Zebra Warnings**, **False Color (`IRE`)**, and **Focus Peaking**
  - **Monochrome Preview**, **Horizontal Mirror**, and **Ghost Overlay** (previous shot at `32%` opacity)
- **Bottom-Center EXIF & Film Simulation Pill:** Displays focal length, aperture, shutter speed, ISO, and **Fujifilm Film Simulation** parsed from MakerNote (`PROVIA`, `Velvia`, `CLASSIC CHROME`, `CLASSIC Neg.`, `REALA ACE`, `ACROS`, etc.).
- **Culling & Comparison:** Star rating (`★`), starred-only filter, and synchronized side-by-side / top-bottom comparison mode.
- **Field Comfort:** Keep screen on (`keepScreenOn`), one-tap max brightness, Dark / Light / System theme, and automatic status-bar icon contrast.

### Camera Setup

1. **NETWORK/USB SETTING → CONNECTION MODE:** `USB TETHER SHOOTING AUTO`
2. **USB POWER SUPPLY / COMM SETTING:** Power Off, Comm On (or Auto)
3. **POWER MANAGEMENT → AUTO POWER OFF:** `OFF`
4. **Card Recording Target:** If you want photos saved both on the phone and on the SD card, ensure the camera's tether recording destination is set to **PC + CARD** in the camera menu. (FujiDeck does not alter your camera's card recording setting.)
5. Connect the phone and camera with a **data-capable USB-C cable**.

### Camera Compatibility & Testing Status

- **Hardware Verified:** Live view streaming and still photo transfer (`JPEG` / `RAF` / `RAW+JPEG`) have been **tested and verified on a real Fujifilm X-T5**.
- **Other Fujifilm Models:** USB detection is not locked to X-T5 — FujiDeck accepts any Fujifilm camera (`VID 0x04CB`) and uses Fujifilm's standard PTP tether protocol (`USB TETHER SHOOTING AUTO`). Other modern X/GFX bodies with tether shooting support (such as **X-H2, X-H2S, X-T4, X-S20, GFX100S, GFX100 II, GFX50S II**) are expected to work as well.
- **Models Without Tether Mode:** Cameras that do not offer `USB TETHER SHOOTING AUTO` (e.g., models with only Card Reader / Webcam USB modes) are not supported.
- **Testing Another Body:** You can use the in-app **Discovery Log** to export `DeviceInfo` and `StorageIDs` if you test on a different Fujifilm model.

### Architecture

```text
FujiDeck/
├── ptp-core/                          # Pure Kotlin/JVM PTP protocol & tether engine
│   ├── src/main/kotlin/.../ptp/       # PtpSession, FujiSession, FujiTetherEngine, RafEmbeddedJpegExtractor
│   └── src/test/kotlin/.../ptp/       # JVM unit tests with fake transport
├── app/                               # Android / Jetpack Compose app (minSdk 30, targetSdk 35)
│   ├── src/main/kotlin/.../
│   │   ├── MainActivity.kt            # USB permission flow, status bar contrast, sharing
│   │   ├── data/                      # MediaStorePhotoRepository (EXIF + MakerNote), TetherSettings
│   │   ├── usb/                       # AndroidUsbPtpTransport, UsbDeviceFinder, SimulatedFujiTransport
│   │   ├── service/                   # TetherForegroundService (connection & session lifecycle)
│   │   ├── discovery/                 # DiscoveryLogger (.txt discovery report)
│   │   └── ui/                        # TetherScreen, LiveViewAnalyzer, Theme
│   └── proguard-rules.pro             # R8/ProGuard release rules
└── THIRD_PARTY_NOTICES.md             # Open-source reference notices
```

### Build, Test & Release Signing

- **Prerequisites:** JDK 17, Android SDK Platform 35 (`ANDROID_HOME` configured)
- **Run Tests:** `.\gradlew.bat :ptp-core:test testDebugUnitTest`
- **Debug APK:** `.\gradlew.bat :app:assembleDebug`
- **Signed Release APK (R8 + Resource Shrinking):** Create `signing.properties` in the project root (git-ignored along with `.signing/`):
  ```properties
  storeFile=.signing/xt5tether.p12
  storePassword=YOUR_PASSWORD
  keyAlias=xt5tether
  keyPassword=YOUR_PASSWORD
  ```
  Then run `.\gradlew.bat :app:assembleRelease` → output at `app/build/outputs/apk/release/app-release.apk`.

---

<a id="türkçe"></a>
## Türkçe

**FujiDeck**, Fujifilm **X-T5** ve USB Tether Shooting destekli X/GFX serisi fotoğraf makinelerini **USB-C** üzerinden Android telefona bağlayan; **saf Kotlin / Jetpack Compose** ile geliştirilmiş stüdyo ve saha monitörü + anlık fotoğraf aktarım uygulamasıdır.

NDK veya `libgphoto2` derlemesi kullanmadan doğrudan **Android USB Host API** ve özelleştirilmiş PTP motoru (`ptp-core`) üzerinde çalışır.

### Öne Çıkan Özellikler

#### USB/PTP Tether & Veri Güvenliği
- **Anlık Çekim Aktarımı (`JPEG`, `RAF`, `RAW+JPEG`):** Deklanşöre basıldığında çekilen kareler canlı görüntüden öncelikli olarak telefona aktarılır.
- **Canlı İzleme (`Live View`):** Gerçek zamanlı FPS ve gecikme (`ms`) göstergesi, ekrana tek dokunuşla HUD gizleme/gösterme.
- **Güvenli `MediaStore` Kayıt:** Dosyalar `Pictures/FujiDeck` (veya seçilen seans alt klasörü) içine `IS_PENDING=1` + `fd.sync()` + boyut doğrulaması ile yazılır; kablo çıkarsa yarım dosya galeriye düşmez. (`.RAF` dosyaları cihaz uyumluluğuna göre `Pictures` veya `Documents/FujiDeck` altına kaydedilir.)
- **Hafıza Kartına Dokunmaz:** SD karttaki dosyalara silme/biçimlendirme komutu gönderilmez; yalnızca doğrulanmış geçici tether tampon nesneleri (`0x10000001`) ve canlı görüntü tamponu (`0x80000001`) temizlenir.
- **Kullanıcı Dostu Bağlantı Yönetimi:** Makine kapatıldığında veya USB kablosu çekildiğinde servis temiz şekilde sonlanır; güvenli bağlantı kesme onay diyalogu ve anlaşılır Türkçe durum/hata mesajları sunar.
- **Bellek Koruması:** Uzun çekim seanslarında OOM oluşmaması için galeride küçük önizlemeler (`320px`), aktif son 12 karede yüksek çözünürlüklü önizleme (`2048px`) tutulur; eski kareler seçildiğinde `MediaStore`'dan anlık yüklenir.

#### Profesyonel Stüdyo Monitörü & Çekim Araçları
- **Etkileşimli Yakınlaştırma (`Zoom & Pan`):** Hem canlı görüntüde (`1x–4x`) hem çekilen fotoğraflarda (`1x–6x`) parmakla yakınlaştırma (pinch-to-zoom), çift dokunma ile odaklama, kaydırma (pan) ve tek tuşla `%100 (1:1)` / Sığdır-Doldur geçişi.
- **Canlı Analiz Araçları:**
  - **3x3 Izgara (`Grid`)** ve **Çerçeve Oranı Maskeleri** (`16:9`, `4:5`, `1:1`, `2.35:1`)
  - **Canlı Luma Histogramı** (32 bant)
  - **Zebra Uyarısı**, **False Color (`IRE`)** ve **Focus Peaking**
  - **Monokrom Önizleme**, **Yatay Aynala (`Mirror`)** ve **Hayalet Bindirme (`Ghost`)**
- **Alt-Orta EXIF & Film Simulation Rozeti:** Odak uzaklığı, diyafram, enstantane, ISO ve Fujifilm MakerNote'tan okunan **Film Simulation** bilgisi (`PROVIA`, `Velvia`, `CLASSIC CHROME`, `CLASSIC Neg.`, `REALA ACE`, `ACROS` vb.).
- **Seçki (`Culling`) ve Karşılaştırma:** Fotoğrafları `★` ile yıldızlama, beğenilenleri filtreleme ve iki fotoğrafı yan yana / alt alta senkronize yakınlaştırma ile karşılaştırma.
- **Saha Konforu:** Ekranı açık tutma (`keepScreenOn`), tek dokunuşla maksimum parlaklık, karanlık/açık/sistem tema desteği ve durum çubuğu ikon kontrastı uyumu.

### Kurulum ve Kamera Hazırlığı

1. **AĞ/USB AYARI → USB BAĞLANTI MODU:** `USB TETHER SHOOTING AUTO`
2. **USB GÜÇ/İLETİŞİM:** Güç Kapalı, İletişim Açık (veya Otomatik)
3. **GÜÇ YÖNETİMİ → OTOMATİK KAPANMA:** `KAPALI`
4. **Kayıt Hedefi:** Fotoğrafların hem telefona aktarılmasını hem de SD karta kaydedilmesini istiyorsanız kamera menüsünden tether kayıt hedefinin **PC + CARD** olduğundan emin olun. (Uygulama kameranın kayıt hedefi ayarını değiştirmez.)
5. Telefon ile makineyi veri aktarımını destekleyen bir **USB-C kablosu** ile bağlayın.

### Kamera Uyumluluğu ve Test Durumu

- **Gerçek Donanım Doğrulaması:** Canlı izleme (`Live View`) ve anlık fotoğraf aktarımı (`JPEG` / `RAF` / `RAW+JPEG`) **gerçek Fujifilm X-T5 üzerinde test edilmiş ve doğrulanmıştır**.
- **Diğer Fujifilm Modelleri:** USB algılama yalnızca X-T5'e kilitli değildir — FujiDeck tüm Fujifilm makineleri (`VID 0x04CB`) tanır ve Fujifilm'in standart PTP tether protokolünü (`USB TETHER SHOOTING AUTO`) kullanır. Tether çekim desteği bulunan diğer modern X/GFX gövdelerinde de (**X-H2, X-H2S, X-T4, X-S20, GFX100S, GFX100 II, GFX50S II** vb.) çalışması beklenir.
- **Tether Modu Olmayan Modeller:** Menüsünde `USB TETHER SHOOTING AUTO` bulunmayan (yalnızca Kart Okuyucu / Webcam modu sunan) makineler desteklenmez.
- **Farklı Model Testi:** Başka bir Fujifilm gövdede test ederken uygulama içindeki **Keşif Logunu Paylaş** özelliği ile `DeviceInfo` ve `StorageIDs` bilgilerini dışa aktarabilirsiniz.

### Derleme, Test ve Release İmzalama

- **Gereksinimler:** JDK 17, Android SDK Platform 35 (`ANDROID_HOME` ayarlı olmalı)
- **Testleri Çalıştırma:** `.\gradlew.bat :ptp-core:test testDebugUnitTest`
- **Debug APK:** `.\gradlew.bat :app:assembleDebug`
- **İmzalı Release APK (R8 + Resource Shrinking):** Proje kök dizininde `signing.properties` dosyasını oluşturun (`.signing/` ile birlikte `.gitignore` kapsamındadır) ve `.\gradlew.bat :app:assembleRelease` komutunu çalıştırın → çıktı: `app/build/outputs/apk/release/app-release.apk`.

---

## Notices / Bildirimler

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for protocol reference attributions. This project is not affiliated with or endorsed by Fujifilm Corporation.
