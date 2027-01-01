# FujiDeck — Fujifilm USB-C Tether & Saha Monitörü

[English](README.md) · [Türkçe](README.tr.md)

**FujiDeck**, Fujifilm **X-T5** ve USB Tether Shooting destekli X/GFX serisi fotoğraf makinelerini **USB-C** üzerinden Android telefona bağlayan; **saf Kotlin / Jetpack Compose** ile geliştirilmiş stüdyo ve saha monitörü + anlık fotoğraf aktarım uygulamasıdır.

NDK veya `libgphoto2` derlemesi kullanmadan doğrudan **Android USB Host API** ve özelleştirilmiş PTP motoru (`ptp-core`) üzerinde çalışır.

---

## Öne Çıkan Özellikler

### USB/PTP Tether & Veri Güvenliği
- **Anlık Çekim Aktarımı (`JPEG`, `RAF`, `RAW+JPEG`):** Deklanşöre basıldığında çekilen kareler canlı görüntüden öncelikli olarak telefona aktarılır.
- **Canlı İzleme (`Live View`):** Gerçek zamanlı FPS ve gecikme (`ms`) göstergesi, ekrana tek dokunuşla HUD gizleme/gösterme.
- **Güvenli `MediaStore` Kayıt:** Dosyalar `Pictures/XT5 Tether` (veya seçilen seans alt klasörü) içine `IS_PENDING=1` + `fd.sync()` + boyut doğrulaması ile yazılır; kablo çıkarsa yarım dosya galeriye düşmez. (`.RAF` dosyaları cihaz uyumluluğuna göre `Pictures` veya `Documents/XT5 Tether` altına kaydedilir.)
- **Hafıza Kartına Dokunmaz:** SD karttaki dosyalara silme/biçimlendirme komutu gönderilmez; yalnızca doğrulanmış geçici tether tampon nesneleri (`0x10000001`) ve canlı görüntü tamponu (`0x80000001`) temizlenir.
- **Kullanıcı Dostu Bağlantı Yönetimi:** Makine kapatıldığında veya USB kablosu çekildiğinde servis temiz şekilde sonlanır; güvenli bağlantı kesme onay diyalogu ve anlaşılır Türkçe durum/hata mesajları sunar.
- **Bellek Koruması:** Uzun çekim seanslarında OOM oluşmaması için galeride küçük önizlemeler (`320px`), aktif son 12 karede yüksek çözünürlüklü önizleme (`2048px`) tutulur; eski kareler seçildiğinde `MediaStore`'dan anlık yüklenir.

### Profesyonel Stüdyo Monitörü & Çekim Araçları
- **Etkileşimli Yakınlaştırma (`Zoom & Pan`):** Hem canlı görüntüde (`1x–4x`) hem çekilen fotoğraflarda (`1x–6x`) parmakla yakınlaştırma (pinch-to-zoom), çift dokunma ile odaklama, kaydırma (pan) ve tek tuşla `%100 (1:1)` / Sığdır-Doldur geçişi.
- **Canlı Analiz Araçları:**
  - **3x3 Izgara (`Grid`)** ve **Çerçeve Oranı Maskeleri** (`16:9`, `4:5`, `1:1`, `2.35:1`)
  - **Canlı Luma Histogramı** (32 bant)
  - **Zebra Uyarısı**, **False Color (`IRE`)** ve **Focus Peaking**
  - **Monokrom Önizleme**, **Yatay Aynala (`Mirror`)** ve **Hayalet Bindirme (`Ghost`)**
- **Alt-Orta EXIF & Film Simulation Rozeti:** Odak uzaklığı, diyafram, enstantane, ISO ve Fujifilm MakerNote'tan okunan **Film Simulation** bilgisi (`PROVIA`, `Velvia`, `CLASSIC CHROME`, `CLASSIC Neg.`, `REALA ACE`, `ACROS` vb.).
- **Seçki (`Culling`) ve Karşılaştırma:** Fotoğrafları `★` ile yıldızlama, beğenilenleri filtreleme ve iki fotoğrafı yan yana / alt alta senkronize yakınlaştırma ile karşılaştırma.
- **Saha Konforu:** Ekranı açık tutma (`keepScreenOn`), tek dokunuşla maksimum parlaklık, karanlık/açık/sistem tema desteği ve durum çubuğu ikon kontrastı uyumu.

---

## Kurulum ve Kamera Hazırlığı

1. **AĞ/USB AYARI → USB BAĞLANTI MODU:** `USB TETHER SHOOTING AUTO`
2. **USB GÜÇ/İLETİŞİM:** Güç Kapalı, İletişim Açık (veya Otomatik)
3. **GÜÇ YÖNETİMİ → OTOMATİK KAPANMA:** `KAPALI`
4. **Kayıt Hedefi:** Fotoğrafların hem telefona aktarılmasını hem de SD karta kaydedilmesini istiyorsanız kamera menüsünden tether kayıt hedefinin **PC + CARD** olduğundan emin olun. (Uygulama kameranın kayıt hedefi ayarını değiştirmez.)
5. Telefon ile makineyi veri aktarımını destekleyen bir **USB-C kablosu** ile bağlayın.

> **Uyumluluk Notu:** Gerçek **Fujifilm X-T5** üzerinde canlı izleme ve dosya aktarımı doğrulanmıştır. `USB TETHER SHOOTING AUTO` destekleyen diğer modern Fujifilm gövdelerinde de (X-H2, X-H2S, X-T4, X-S20, GFX serisi vb.) çalışması beklenir; farklı modellerde doğrulama için uygulama içindeki **Keşif Logu** paylaşılabilir.

---

## Proje Mimarisi

```text
FujiDeck/
├── ptp-core/                          # Saf Kotlin/JVM PTP protokol ve tether motoru
│   ├── src/main/kotlin/.../ptp/       # PtpSession, FujiSession, FujiTetherEngine, RafEmbeddedJpegExtractor
│   └── src/test/kotlin/.../ptp/       # Sahte transport ile JVM birim testleri
├── app/                               # Android / Jetpack Compose uygulaması (minSdk 30, targetSdk 35)
│   ├── src/main/kotlin/.../
│   │   ├── MainActivity.kt            # USB izin akışı, sistem çubuğu kontrastı, paylaşım
│   │   ├── data/                      # MediaStorePhotoRepository (EXIF + MakerNote), TetherSettings
│   │   ├── usb/                       # AndroidUsbPtpTransport, UsbDeviceFinder, SimulatedFujiTransport
│   │   ├── service/                   # TetherForegroundService (bağlantı & oturum yönetimi)
│   │   ├── discovery/                 # DiscoveryLogger (.txt keşif raporu)
│   │   └── ui/                        # TetherScreen, LiveViewAnalyzer, Theme
│   └── proguard-rules.pro             # R8/ProGuard release kuralları
└── THIRD_PARTY_NOTICES.md             # Açık kaynak referans bildirimleri
```

---

## Derleme, Test ve Release İmzalama

### Gereksinimler
- JDK 17
- Android SDK Platform 35 (`ANDROID_HOME` ayarlı olmalı)

### Testleri Çalıştırma

```powershell
.\gradlew.bat :ptp-core:test testDebugUnitTest
```

### Debug APK

```powershell
.\gradlew.bat :app:assembleDebug
```

### İmzalı Release APK (R8 + Resource Shrinking)
`release` derlemesi `isMinifyEnabled = true` ve `isShrinkResources = true` ile küçültülür. İmzalı APK üretmek için proje kök dizininde `signing.properties` dosyası bulunmalıdır (bu dosya ve `.signing/` klasörü `.gitignore` ile hariç tutulmuştur):

```properties
storeFile=.signing/xt5tether.p12
storePassword=SIFRENIZ
keyAlias=xt5tether
keyPassword=SIFRENIZ
```

Ardından:

```powershell
.\gradlew.bat :app:assembleRelease
```

Çıktı: `app/build/outputs/apk/release/app-release.apk`

---

## Bildirimler

Üçüncü parti referanslar ve protokol bildirimleri için [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) dosyasına bakın. Bu proje Fujifilm Corporation ile resmi bir bağlantıya sahip değildir.
