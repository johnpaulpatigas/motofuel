# Repository Guidelines

Guidance for AI assistants working in **MotoFuel** — a single-module Android app (`:app`) for motorcycle refuel logs and on-device fuel economy estimation.

## Project Overview

MotoFuel stores refueling events locally (odometer, liters, optional price, timestamp), derives interval km between stops, and estimates km/L with an online **RLS + Huber + CUSUM** engine. Partial tank fills are supported; full-tank-to-full-tank is not required. Settings (tank capacity, target km/L, theme) live in SharedPreferences; persistence is **local-only** (no account, no backend). User migration path is **JSON export/import** in Settings (SAF), not Android cloud backup of the DB.

## Architecture & Data Flow

Single activity, no NavHost. UI is a **3-tab `HorizontalPager`** inside `DashboardScreen` (Overview, Analytics, Settings).

```mermaid
flowchart LR
  UI[Compose screens / components]
  VM[FuelViewModel]
  Repo[RefuelingRepositoryImpl]
  DAO[RefuelingDao + Room]
  Prefs[MotoFuelPreferences]
  Eng[EstimationEngine singleton]

  UI --> VM
  VM --> Prefs
  VM --> Repo
  Repo --> DAO
  Repo --> Eng
  Repo --> Prefs
  DAO -->|Flow emissions| Repo
  Eng -->|FuelSnapshot| Repo
  Repo -->|StateFlow updates| VM
```

**Read path:** `RefuelingDao.getAllChronological()` → `observeFuelSnapshot(tank, target)` maps on `Dispatchers.Default` → `EstimationEngine.computeFuelSnapshot()` → `FuelViewModel` updates `records` + `estimation`. Tank/target come from `_settingsConfig`; `flatMapLatest` re-subscribes when those change.

**Write path:** ViewModel calls repository `validateAndAdd` / `validateAndUpdate` / `deleteById` / `deleteAll` / `importDataJson`. Room emits → engine re-derives intervals and re-estimates. `intervalKm` and `currentKmLiters` are **never** stored in Room; always computed in the engine.

**Invariants assistants must respect**

- **Sort order:** `odometerKm ASC`, then `timestamp ASC` (`sortedForFuelIntervals`). All interval math and validation use this order.
- **Add:** new odometer must be **strictly greater** than global `max(odometerKm)`.
- **Update:** odometer must be **strictly between** chronological neighbors.
- **Import:** after sort, odometer must **strictly increase**; unsupported `schemaVersion` rejected.
- **Baseline:** first record has `intervalKm == null` (no RLS update until a valid interval exists).
- **EstimationEngine** is a Hilt **singleton** with an in-process derivation cache; edits/deletes/import bust full recompute; appends can be incremental. Use `clearDerivationCacheForTests()` in unit tests when reusing one engine instance across cases.

## Key Directories

| Path | Purpose |
|------|---------|
| `app/src/main/java/.../motofuel/` | All production Kotlin |
| `data/local/` | Room (`AppDatabase`, entities, DAO), prefs, `DataExporter`, backup DTOs |
| `data/model/` | `RefuelingRecord`, `EstimationResult`, theme enums |
| `data/repository/` | `RefuelingRepository`, `ValidationResult`, `FuelSnapshot` |
| `engine/` | RLS, CUSUM, `EstimationEngine` |
| `di/AppModule.kt` | Hilt bindings (DB, DAO, prefs, singleton engine, repository) |
| `ui/viewmodel/` | `FuelViewModel`, `FuelUiState` |
| `ui/screens/` | `DashboardScreen` (coordinator), tab content |
| `ui/components/` | Sheets, dialogs, charts, lists |
| `ui/theme/` | Material 3 theming |
| `util/` | `FormatUtils`, import byte limits (`IoLimits`) |
| `app/src/test/` | JVM unit tests (engine, repo, VM, export, integration) |
| `app/src/androidTest/` | Template instrumented test only |
| `app/schemas/` | Exported Room JSON (version 1) |
| `gradle/libs.versions.toml` | Central dependency versions |

## Development Commands

Run from repo root (`./gradlew`):

| Task | Command |
|------|---------|
| Debug APK | `./gradlew :app:assembleDebug` |
| Release APK | `./gradlew :app:assembleRelease` |
| Unit tests (preferred) | `./gradlew :app:testDebugUnitTest` |
| Single test class | `./gradlew :app:testDebugUnitTest --tests 'com.johnpaulpatigas.motofuel.engine.EstimationEngineTest'` |
| Lint | `./gradlew :app:lintDebug` |
| Check (tests + lint, etc.) | `./gradlew check` |
| Instrumented (device API ≥ 32) | `./gradlew :app:connectedDebugAndroidTest` |

Open in **Android Studio** and run the `app` configuration for interactive debugging.

## Code Conventions & Common Patterns

**Stack:** Kotlin, Jetpack Compose (Material 3), Hilt, Room, coroutines + Flow, kotlinx.serialization for backup JSON. Official Kotlin style (`gradle.properties`).

**DI:** `@HiltAndroidApp` → `@AndroidEntryPoint` `MainActivity` → `@HiltViewModel` `FuelViewModel`. New singletons belong in `AppModule` (`SingletonComponent`).

**State:** One `MutableStateFlow<FuelUiState>`; dialog flags and staged import JSON on the same state object. User feedback: `validationError` (forms) vs `userMessage` (snackbar in `DashboardScreen`).

**Errors:** Repository mutations return `sealed class ValidationResult { Success; Error(message) }`. Import/export use layered validation + `ValidationResult` or typed exceptions (`UnsupportedBackupSchemaException`, `BoundedUtf8Read.TooLarge`).

**Threading:** Repository CPU work on `Dispatchers.Default` (`flowOn` / `withContext`); ViewModel SAF I/O on `Dispatchers.IO`. Do not call Room suspend functions from Composables.

**Naming:** `*Entity` / `*Dao` (Room), `*RepositoryImpl`, engine internals `RlsState` / `FuelEstimationSnapshot` vs repository `FuelSnapshot`.

**UI:** Tab screens take `FuelUiState` + lambdas; Settings takes `FuelViewModel` (prefs + SAF launchers). Many validation strings are **inline English** in Kotlin, not `strings.xml`.

**Backup:** Export writes **v2** `{ schemaVersion: 2, settings?, records }`. Import accepts v2 or legacy v1 top-level array. Import capped at **4 MiB** (`MAX_BACKUP_IMPORT_BYTES`). Auto backup XML **excludes** DB and prefs — document JSON path for data portability.

**Debug DB:** `fallbackToDestructiveMigration()` in debug — schema bumps wipe local data in debug builds.

## Important Files

| File | Role |
|------|------|
| `MotoFuelApplication.kt` | Hilt application |
| `MainActivity.kt` | `MotoFuelTheme` + `DashboardScreen` |
| `FuelViewModel.kt` | State, settings `flatMapLatest`, CRUD, import/export |
| `RefuelingRepositoryImpl.kt` | Validation rules, snapshot pipeline, import replace |
| `EstimationEngine.kt` | Derivation, cache, `evaluate` |
| `AppDatabase.kt` / `RefuelingDao.kt` | `motofuel_database`, chronological queries |
| `PreferencesManager.kt` | `MotoFuelPreferences` |
| `DataExporter.kt` / `MotoFuelBackup.kt` | JSON schema v1/v2 |
| `AppModule.kt` | Wiring |
| `app/build.gradle.kts` | SDK 37, min 32, JDK 17, Room schema dir |
| `gradle/libs.versions.toml` | AGP 9.3.3, Kotlin 2.2.10, Compose BOM, Room, Hilt |
| `app/proguard-rules.pro` | R8 keeps for Room, Hilt, serialization |
| `app/src/main/res/xml/backup_rules.xml` | Cloud backup exclusions |
| `README.md` | Human-facing overview (complement this doc) |

**Footgun:** `getDerivedRecords()` / `observeFuelSnapshot()` with default `0.0` tank/target are fine for records-only; pass real prefs values when testing estimation behavior.

## Runtime/Tooling Preferences

- **Android-only** — no Node, Bun, or npm in this repo.
- **JDK 17** for app bytecode; Gradle may use a newer daemon JVM via `gradle/gradle-daemon-jvm.properties` and Foojay resolver in `settings.gradle.kts`.
- **Gradle 9.5**, configuration cache enabled.
- **KSP** (not KAPT) for Room and Hilt; `ksp.useKSP2=false`.
- **No detekt / ktlint / Spotless** — rely on Android Lint (`lintDebug`) and compiler.
- **No CI** in `.github/` — verify locally before merge.

## Testing & QA

| Framework | Use |
|-----------|-----|
| JUnit 4 | All unit tests |
| kotlinx-coroutines-test | `FuelViewModelTest` only (`UnconfinedTestDispatcher`, `Dispatchers.setMain`) |
| AndroidJUnit4 + Espresso/Compose test libs | `ExampleInstrumentedTest` placeholder only |

**Patterns:** Construct `EstimationEngine()` directly for pure math tests. Repository tests use **`FakeRefuelingDao`** (in `RefuelingRepositoryTest.kt`) + **`FakeMotoFuelPreferences`** + real `EstimationEngine`. `RefuelingIntegrationTest` runs numbered end-to-end scenarios (CRUD, noise, backup). No MockK/Mockito/Hilt test modules.

**Coverage expectations:** Behavior-heavy areas are **engine** (RLS, CUSUM, cache), **repository validation/import**, **DataExporter** roundtrips, and **ViewModel** dialog/validation paths. Compose UI, real Room on device, and Hilt graph are **not** covered by current tests — avoid regressions that only surface on device without extending tests.

When changing estimation or odometer rules, run at least:

```bash
./gradlew :app:testDebugUnitTest --tests 'com.johnpaulpatigas.motofuel.engine.*' \
  :app:testDebugUnitTest --tests 'com.johnpaulpatigas.motofuel.repository.RefuelingRepositoryTest' \
  :app:testDebugUnitTest --tests 'com.johnpaulpatigas.motofuel.RefuelingIntegrationTest'
```

(Or `:app:testDebugUnitTest` for the full unit suite.)