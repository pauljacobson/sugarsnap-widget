# SugarSnap Widget

[![CI](https://github.com/pauljacobson/sugarsnap-widget/actions/workflows/ci.yml/badge.svg)](https://github.com/pauljacobson/sugarsnap-widget/actions/workflows/ci.yml)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

A lightweight native Android home-screen widget that displays live blood glucose readings from a [Nightscout](https://nightscout.github.io/) server.

> **Medical Disclaimer:** SugarSnap Widget is an independent, open-source informational display for Nightscout data and is **not a medical device**. Readings may be delayed, stale, or unavailable due to network, server, or OS background restrictions. **Do not make medical, treatment, or insulin dosing decisions based solely on this widget**—always verify readings with your primary CGM receiver, official CGM app, or blood glucose meter.

## Screenshots

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/widget-picker.png" alt="SugarSnap Widget in Android widget picker" width="240" /><br />
      <strong>Widget Preview (In Range)</strong>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/widget-home.png" alt="SugarSnap Widget on Android home screen" width="240" /><br />
      <strong>Home Screen (Initial / Stale State)</strong>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/settings.png" alt="SugarSnap Widget Settings panel" width="240" /><br />
      <strong>Settings Panel</strong>
    </td>
  </tr>
</table>

## Features

- **Resizable `2×1` Glance widget** for Android phones and tablets (API 26+) with responsive typography when stretched larger
- **5-minute background polling** via WorkManager self-rescheduling `OneTimeWorkRequest`
- **Tap-to-refresh** directly on the widget (or **Tap to set up** when not yet configured)
- **Color-coded range backgrounds** (Low, In Range, High, Urgent High, and >15m Stale)
- **Hardened Nightscout authentication** supporting HTTPS-only connections, read-only Access Tokens (`?token=...`) or SHA-1 `API-SECRET` headers, Android Keystore AES-256-GCM encryption at rest, no redirect credential forwarding, and bounded responses
- **Companion Material 3 settings app** with live connection testing, threshold validation, and a one-tap Battery Optimization shortcut

---

## Configuring SugarSnap Widget

You can open the settings panel in three ways:
- Open **SugarSnap Widget** from your app drawer.
- Tap the widget on your home screen while it shows **Tap to set up**.
- Long-press an existing widget on your home screen and tap the **reconfigure (pencil/settings)** icon.

### 1. Nightscout Connection

| Field | Required | Description |
| :--- | :---: | :--- |
| **Nightscout URL** | Yes | Your Nightscout base HTTPS URL (e.g. `https://my-cgm.example.com`). Plain hostnames default to `https://` and trailing `/api/v1/...` suffixes are stripped automatically. Cleartext `http://` URLs are rejected. |
| **Access Token** | Optional *(recommended)* | A read-only Nightscout token created in **Nightscout → Admin Tools → Subjects** (granting the `readable` role). Sent as `?token=...` on `/api/v1/entries/current.json`. |
| **API Secret** | Optional | Your Nightscout `API_SECRET` if your server requires it instead of an Access Token. Plaintext values are hashed to lowercase SHA-1 *before* saving, or you may paste an existing 40-character SHA-1 hash. |

> **Security note:** Both the **Access Token** and hashed **API Secret** are encrypted at rest with an Android Keystore `AES-256-GCM` key and excluded from Android cloud backups and device-to-device transfers.

### 2. Target Thresholds (`mg/dL`)

Set your personal range boundaries (**Low < High < Urgent**) to control the widget's background color:

| State | Default Range | Background Color |
| :--- | :--- | :--- |
| **Low** | `< 70` | Red (`#D32F2F`) |
| **In Range** | `70 – 180` | Green (`#2E7D32`) |
| **High** | `181 – 250` | Amber (`#F57C00`) |
| **Urgent High** | `> 250` | Dark Red (`#C62828`) |
| **Stale / No Data** | Older than `15m` or missing | Muted Gray-Blue (`#546E7A`) |

Trend arrows map directly from Nightscout's `direction` field: `↑↑` (`DoubleUp`), `↑` (`SingleUp`), `↗` (`FortyFiveUp`), `→` (`Flat`), `↘` (`FortyFiveDown`), `↓` (`SingleDown`), `↓↓` (`DoubleDown`), and `•` (unknown/none).

### 3. Test & Save

1. Tap **Test** to fetch a live reading from your Nightscout server and verify your URL and token/secret (e.g., `Connected: 118 → (2m ago)`).
2. Tap **Save & Refresh** to encrypt and store your settings and immediately update any placed widgets.

### 4. Disable Battery Optimization (Recommended)

Android Doze mode and manufacturer battery managers (such as Samsung One UI) can delay 5-minute background polling unless exempted:

1. In **SugarSnap Widget Settings**, tap **Open Battery Settings** (or open **Settings → Apps → SugarSnap Widget → Battery**).
2. Set battery usage to **Unrestricted**.
3. Return to the app—the card will update to **Battery Optimization: Unrestricted**.

### 5. Place & Resize the Widget

1. Long-press an empty area on your home screen → **Widgets** → **SugarSnap Widget**.
2. Drag **Blood Glucose** (`2×1`) onto your home screen.
3. Long-press the widget to resize it horizontally or vertically—text scales automatically for larger phone and tablet layouts.
4. Tap the widget anytime to trigger an immediate refresh.

---

## Project Structure

```text
app/src/main/
├── AndroidManifest.xml
├── java/com/sugarsnap/widget/
│   ├── data/
│   │   ├── GlucoseReading.kt     # Models, Nightscout URL/JSON/SHA-1 helpers, formatting
│   │   ├── GlucoseSettings.kt    # Encrypted Preferences DataStore settings & validation
│   │   ├── NightscoutClient.kt   # HTTPS-only, no-redirect, bounded HttpURLConnection client
│   │   └── SecretCipher.kt       # Android Keystore AES-256-GCM credential encryption
│   ├── ui/
│   │   ├── MainActivity.kt       # Compose settings screen & widget configure activity
│   │   └── theme/Theme.kt        # Material 3 dynamic light/dark theme
│   ├── widget/
│   │   ├── GlucoseWidget.kt      # Responsive Jetpack Glance widget & AppWidgetReceiver
│   │   └── RefreshAction.kt      # Tap-to-refresh ActionCallback
│   └── worker/
│       └── GlucoseFetchWorker.kt # 5-minute CoroutineWorker polling loop
└── res/
    ├── drawable/                 # Launcher background gradient & widget preview background
    ├── layout/widget_preview.xml # Widget picker preview
    ├── mipmap-anydpi/            # Adaptive launcher icon XMLs
    ├── mipmap-{mdpi..xxxhdpi}/   # Adaptive foreground icon PNGs
    ├── values/                   # Strings & light/dark themes
    └── xml/                      # Widget metadata, network security & backup exclusion rules
```

---

## Building & Installing on Your Devices

### Option A: Android Studio
1. Open this folder (`sugarsnap-widget`) in **Android Studio** (Ladybug or newer, JDK 17).
2. Let Gradle sync automatically using `gradle/wrapper/gradle-wrapper.properties` (Gradle `8.11.1`, AGP `8.7.3`, Kotlin `2.0.21`).
3. Connect your Android phone or tablet via USB (with **USB Debugging** enabled) and click **Run** — or build an APK via **Build → Build Bundle(s) / APK(s) → Build APK(s)**.

### Option B: Command Line (Gradle + Android CLI / ADB)
Requires JDK 17 and Android SDK (API 35):

```bash
# Run unit tests
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ./gradlew testDebugUnitTest

# Run Android Lint
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ./gradlew lintDebug

# Build debug APK
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ./gradlew assembleDebug

# Install directly to a connected Android device (via Android CLI or ADB)
android install --apks=app/build/outputs/apk/debug/app-debug.apk
# or: ~/Library/Android/sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To sideload onto another device without USB, copy `app/build/outputs/apk/debug/app-debug.apk` to the device and open it to install (allow installing unknown apps when prompted). For daily use on personal devices, build a signed release APK (`assembleRelease` with a local keystore kept outside git) so `android:debuggable` is disabled and R8 minification is enabled.

---

## License

Copyright (C) 2026 Paul Jacobson

This program is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version**.

See [LICENSE](LICENSE) for the full text.
