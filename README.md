# FujiDeck — Fujifilm USB-C Tether & Field Monitor

[English](README.md) · [Türkçe](README.tr.md)

**FujiDeck** turns your Android phone into a USB-C tethered field monitor and instant photo-review deck for **Fujifilm X-T5** and compatible Fujifilm X/GFX cameras. Built in **pure Kotlin & Jetpack Compose** directly on top of the **Android USB Host API** and a custom PTP engine (`ptp-core`) — with zero NDK or `libgphoto2` dependencies.

---

## Highlights

### USB/PTP Tethering & Data Safety
- **Instant Still Transfer (`JPEG`, `RAF`, `RAW+JPEG`):** Captured photos are downloaded with higher priority than live view frames as soon as the shutter fires.
- **Live View Streaming:** Real-time FPS and latency (`ms`) telemetry, plus single-tap HUD show/hide.
- **Atomic `MediaStore` Writes:** Photos are saved to `Pictures/XT5 Tether` (or your chosen session subfolder) using `IS_PENDING=1`, `fd.sync()`, and byte-size verification so partial files never appear in the gallery on cable disconnect. (`.RAF` files fall back to `Documents/XT5 Tether` on devices that restrict custom RAW MIME types in `MediaStore.Images`.)
- **SD Card Safe:** FujiDeck never sends delete or format commands to your SD card; only verified temporary tether buffer objects (`0x10000001`) and live view frames (`0x80000001`) are cleared.
- **Graceful Disconnect & Friendly Warnings:** Turning off the camera or unplugging USB cleanly stops the foreground service and returns to the connection screen with clear status messages, plus a confirmation dialog before closing an active session.
- **Memory-Bounded Gallery:** Uses `320px` thumbnails in the gallery strip and keeps `2048px` previews for the most recent 12 shots to prevent `OutOfMemoryError` on long studio sessions, reloading older shots on demand from `MediaStore`.

### Studio Monitor & Review Tools
- **Smooth Zoom & Pan:** Pinch-to-zoom (`1x–6x` on photos, `1x–4x` on live view), centroid-aware double-tap zoom, bounded panning, and one-tap `100% (1:1)` / Fit-Fill toggle.
- **Live View Overlays:**
  - **Rule-of-Thirds Grid** and **Frame Aspect Guides** (`16:9`, `4:5`, `1:1`, `2.35:1`)
  - **Real-Time Luma Histogram** (32-bin)
  - **Zebra Warnings**, **False Color (`IRE`)**, and **Focus Peaking**
  - **Monochrome Preview**, **Horizontal Mirror**, and **Ghost Overlay** (previous shot at `32%` opacity)
- **Bottom-Center EXIF & Film Simulation Pill:** Displays focal length, aperture, shutter speed, ISO, and **Fujifilm Film Simulation** parsed from MakerNote (`PROVIA`, `Velvia`, `CLASSIC CHROME`, `CLASSIC Neg.`, `REALA ACE`, `ACROS`, etc.).
- **Culling & Comparison:** Star rating (`★`), starred-only filter, and synchronized side-by-side / top-bottom comparison mode.
- **Field Comfort:** Keep screen on (`keepScreenOn`), one-tap max brightness, Dark / Light / System theme, and automatic status-bar icon contrast.

---

## Camera Setup (Fujifilm X-T5 & Compatible Bodies)

1. **NETWORK/USB SETTING → CONNECTION MODE:** `USB TETHER SHOOTING AUTO`
2. **USB POWER SUPPLY / COMM SETTING:** Power Off, Comm On (or Auto)
3. **POWER MANAGEMENT → AUTO POWER OFF:** `OFF`
4. **Card Recording Target:** If you want photos saved both on the phone and on the SD card, ensure the camera's tether recording destination is set to **PC + CARD** in the camera menu. (FujiDeck does not alter your camera's card recording setting.)
5. Connect the phone and camera with a **data-capable USB-C cable**.

> **Compatibility:** Live view and still transfer are verified on a real **Fujifilm X-T5**. Other modern Fujifilm X/GFX bodies with `USB TETHER SHOOTING AUTO` (such as X-H2, X-H2S, X-T4, X-S20, GFX100S, GFX100 II) are expected to work as well; use the in-app **Discovery Log** to inspect `DeviceInfo` and `StorageIDs` on other models.

---

## Architecture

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

---

## Build, Test & Release Signing

### Prerequisites
- JDK 17
- Android SDK Platform 35 (`ANDROID_HOME` configured)

### Run Unit Tests

```powershell
.\gradlew.bat :ptp-core:test testDebugUnitTest
```

### Build Debug APK

```powershell
.\gradlew.bat :app:assembleDebug
```

### Build Signed Release APK (R8 + Resource Shrinking)
Release builds enable `isMinifyEnabled = true` and `isShrinkResources = true`. Create a `signing.properties` file in the project root (both `signing.properties` and `.signing/` are git-ignored):

```properties
storeFile=.signing/xt5tether.p12
storePassword=YOUR_PASSWORD
keyAlias=xt5tether
keyPassword=YOUR_PASSWORD
```

Then run:

```powershell
.\gradlew.bat :app:assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`

---

## Notices

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for protocol reference attributions. This project is not affiliated with or endorsed by Fujifilm Corporation.
