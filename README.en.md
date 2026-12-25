[日本語](./README.md) | **English**

# PrecisionGPS-Android

An Android application for real-time comparison and logging of raw GPS (GNSS) and Fused location accuracy, with detailed GNSS diagnostics including L1/L5 frequency bands, C/N₀, DOP, NMEA sentences, raw GNSS measurements, and CSV/ZIP export (UI supports **English** and **Japanese**: **GPS Precision** / **GPS精度計**).

> **Current Version**: `v1.7.1`

## Download & Install (APK)

- **Latest Release**: [Download the latest PrecisionGPS-Android APK](https://github.com/haijigif/PrecisionGPS-Android/releases/latest)

1. Download `PrecisionGPS-Android-v*.apk` from **Assets** on your Android device.
2. Open the downloaded APK and allow installation from unknown sources if prompted.
3. Grant location permission (and notification permission for background logging) on first launch.

> *Note*: Release APKs are signed differently from Google AI Studio or Debug builds and cannot be installed over them. Export your logs to CSV before replacing an existing build.

---

## Key Features

### 1. Measure Tab (Real-Time Monitoring)
- **Accuracy & Core Telemetry**: Displays raw GPS / Fused horizontal accuracy (68% error radius), vertical accuracy, latitude/longitude, altitude, speed, and bearing.
- **Satellites & Signal Quality**: Satellites used/visible, per-constellation breakdown (GPS / QZSS / GLONASS / Galileo / BeiDou), frequency bands (L1 / L5), average/max C/N₀, and DOP (HDOP / VDOP / PDOP).
- **GNSS Skyplot**: Visualizes satellite azimuth, elevation, and fix usage.
- **Usability**: Keep-screen-on toggle during measurement, dark/light theme switch, **English / Japanese UI language switching** (`System / 日本語 / English` in Settings plus Android 13+ Per-App Language Preferences), and long-press glossary dialogs for GNSS terms.

### 2. Background Logging
- Uses a foreground service (`GpsRecordingService`) to keep logging continuously even while using navigation or other apps.

### 3. Graph Tab (Timeline, Diagnostics & Distribution)
- **Accuracy Timeline**: **Dual-series comparison** of raw GPS and Fused accuracy with series toggles, target accuracy line, pinch/button zoom, fullscreen mode, and scrub inspection.
- **Detailed Diagnostics Charts**:
  - Frequency bands (L1 / L5) & constellation usage
  - Time-aligned Raw GPS ↔ Fused position discrepancy
  - Raw observation anomalies (multipath / ADR / clock)
  - NMEA fix quality (Mode / Quality)
  - Fix age (Raw / Fused)
- **Accuracy Distribution**: Histogram/distribution chart of recorded accuracy values.
- **Position Drift**: Scatter plot illustrating coordinate drift.

### 4. Advanced GNSS Diagnostics & System Shortcuts
- **Time-Aligned Raw ↔ Fused Discrepancy**: Compensates for timestamp skew while moving.
- **NMEA Parsing**: Extracts GSA / GGA / GST fields.
- **Raw GNSS Measurements**: Clock bias/drift uncertainty, ADR valid/cycle-slip/reset counts, pseudorange rate uncertainty, and satellite time uncertainty.
- **Device Environment**: Charging state, battery temperature, screen ON/OFF state, and accelerometer standard deviation (`accel_std`).
- **System Setting Shortcuts**: Estimates the "Google Location Accuracy" state and provides shortcuts to both Location Accuracy settings and Developer Options.

### 5. Logs & CSV / ZIP Export
- **Session Management**: Stores sessions and points locally in a Room database with rename/notes editing and summary statistics (CEP50 / R95).
- **Export Formats**:
  - **Main Log CSV (61 columns)**: Accuracy, coordinates, altitude, speed, satellites, L1/L5, DOP, NMEA, raw measurements, device environment, anomaly flags, and Google Location Accuracy state (`google_location_accuracy_on`).
  - **Anomaly Satellite Snapshot CSV (13 columns)**: Per-satellite details captured during anomalies (omitted if no anomalies occurred).
  - **Bulk ZIP Export**: Bundles available CSV files into a single ZIP archive.
- **Destinations**: Google Drive, device/cloud storage via SAF, or the Android share sheet.

---

## Requirements & Tech Stack

| Item | Details |
|---|---|
| OS Support | Android 7.0+ (`minSdk 24` / `targetSdk 36` / `compileSdk 36`) |
| Language & UI | Kotlin 2.4.21 / Jetpack Compose (Material 3) |
| Local Storage | Room 2.7.0 / DataStore Preferences 1.1.7 |
| Location | Google Play Services Location 21.3.0 / Android Location & GNSS APIs |
| Build | Gradle Wrapper (Java 11) / AGP 9.1.1 |

> *Note*: Availability of certain advanced diagnostics (such as L5 reception, raw GNSS measurements, and NMEA `$GNGST`) depends on your device hardware and Android OS version.

---

## Build Instructions

1. Clone the repository:
   ```bash
   git clone https://github.com/haijigif/PrecisionGPS-Android.git
   cd PrecisionGPS-Android
   ```
2. Open the project in **Android Studio**, sync Gradle, and run it on a device or emulator.
3. To build and run unit tests from the command line:
   ```bash
   ./gradlew assembleDebug
   ./gradlew testDebugUnitTest
   ```

> **Release Signing**: The `release` build reads signing credentials from environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD`). Do not commit keystores or passwords to the repository.

---

## Permissions

| Permission | Purpose |
|---|---|
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Measuring GPS / Fused accuracy and satellite reception |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_LOCATION` | Continuous background location logging |
| `POST_NOTIFICATIONS` | Showing the ongoing recording notification |

---

## Privacy Notice

- All logged location data is stored **only on your device** and is never automatically uploaded to any external server.
- Exported CSV/ZIP files contain **actual latitude/longitude coordinates and movement history**. Please review and sanitize them before sharing publicly or attaching to issues.

---

## AI-Assisted Development

This project was developed with assistance from AI tools such as Google AI Studio / Gemini.

---

## License

Licensed under the [GNU General Public License v3.0](./LICENSE).
