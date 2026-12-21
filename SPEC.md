# SugarSnap — Android Blood Glucose Widget Technical Specification

## 1. Overview
A lightweight native Android home-screen widget built with **Kotlin**, **Jetpack Glance**, **Jetpack Compose (Material 3)**, **Jetpack DataStore**, and **WorkManager**. It polls a Nightscout server (`/api/v1/entries/current.json`) every 5 minutes, displays the latest blood glucose reading, trend arrow, and reading age, color-codes the background based on user-configured thresholds, flags stale data, and supports tap-to-refresh.

### Target Devices & Distribution
- **Targets:** Personal Android phone and Android tablet (API 26+, resizable `2×1` default widget layout).
- **Distribution:** Sideloaded APK (no Play Store publishing required).
- **Post-install requirement:** Battery optimization set to **Unrestricted** on each device so Doze mode does not stall 5-minute polling.

---

## 2. Architecture & Design Decisions
- **Package / Application ID:** `com.sugarsnap.widget`
- **UI Framework:**
  - Home-screen widget: **Jetpack Glance** (`1.1.1`) for declarative Compose-style AppWidgets.
  - Companion settings & widget configuration screen: **Jetpack Compose Material 3** (`MainActivity`).
- **State & Configuration:**
  - `Preferences DataStore` (`SettingsStore`) stores the Nightscout base URL, optional read-only Access Token (`?token=...`), optional API Secret (automatically SHA-1 hashed when entered in plaintext), and target range thresholds.
  - Thresholds are mirrored into Glance widget state during fetches for zero-I/O rendering.
- **Background Polling:**
  - `GlucoseFetchWorker` (`CoroutineWorker`) chains a self-rescheduling `OneTimeWorkRequest` (5-minute initial delay) using `ExistingWorkPolicy.APPEND_OR_REPLACE` inside `doWork()` so the worker never cancels itself while running, bypassing `PeriodicWorkRequest`'s 15-minute minimum floor.
  - Even when a network request fails, the worker still re-renders the widget so the displayed age ticks upward and transitions to the stale state after 15 minutes.
  - `GlucoseWidgetReceiver` starts polling on `onEnabled` and cancels `"glucose_poll"` on `onDisabled` when the last widget is removed.
- **Tap-to-Refresh:**
  - Glance `RefreshAction` enqueues an immediate `OneTimeWorkRequest` using `ExistingWorkPolicy.REPLACE` on `"glucose_poll"`, reusing worker logic and keeping the 5-minute loop synchronized.
- **Stale-Data Guardrail:**
  - If a reading is older than **15 minutes** (or missing), the widget switches to a muted gray-blue background (`#546E7A`).
- **Color Thresholds (default mg/dL, user-configurable):**
  - Low (`< low`, default `70`): `#D32F2F` (Red)
  - In range (`low..high`, default `70–180`): `#2E7D32` (Green)
  - High (`high+1..urgentHigh`, default `181–250`): `#F57C00` (Amber)
  - Urgent high (`> urgentHigh`, default `250`): `#C62828` (Dark Red)
  - Stale / no data: `#546E7A` (Muted gray-blue)
