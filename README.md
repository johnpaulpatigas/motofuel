# MotoFuel

Android app for logging motorcycle refuels and tracking fuel economy on-device—without requiring full-tank-to-full-tank fillups.

## Features

- **Refueling log** — Record odometer, liters, optional price, and timestamp. Edit or delete entries; intervals between stops are derived automatically.
- **Fuel economy estimates** — Online recursive least squares (RLS) with exponential forgetting, Huber robustness, and CUSUM change detection for trends and reliability.
- **Overview & analytics** — Hero summary, stats grid, efficiency trends, and history list.
- **Settings** — Tank capacity, target km/L, theme (light / dark / system), JSON export and import via Storage Access Framework.
- **Local-first** — Room database on the device; no account or network required.

## Requirements

| Item | Version |
|------|---------|
| Android (device/emulator) | API 32+ (Android 12L) |
| JDK | 17 |
| Android Studio | Recent release with AGP 9.x support |

## Build & run

```bash
./gradlew :app:assembleDebug
```

Install the debug APK from `app/build/outputs/apk/debug/`, or open the project in Android Studio and run the `app` configuration.

Release builds use R8/ProGuard (`./gradlew :app:assembleRelease`).

## Tests

```bash
./gradlew :app:testDebugUnitTest
```

Unit tests cover the estimation engine, repository, backup/export, and view model.

## Tech stack

- **UI** — Jetpack Compose, Material 3
- **Architecture** — Hilt, `ViewModel`, Kotlin coroutines / Flow
- **Persistence** — Room, SharedPreferences for settings
- **Serialization** — kotlinx.serialization (JSON backup format)

## Project layout

```
app/src/main/java/com/johnpaulpatigas/motofuel/
├── data/          # Room entities, repository, backup export/import
├── di/            # Hilt modules
├── engine/        # RLS, CUSUM, fuel snapshot computation
├── ui/            # Compose screens, components, theme, ViewModel
└── util/          # Formatting and I/O limits
```

## Backup format

Export produces a versioned JSON document (records + settings). Import replaces all local refueling data after confirmation—export first if you need a copy of the current logs.

---

**Package:** `com.johnpaulpatigas.motofuel` · **Version:** 1.0.0