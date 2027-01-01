# Architecture roadmap (audit §3–4 follow-up)

This plan covers the structural items from [audit-2026-10-28.md](audit-2026-10-28.md) §3 that were left open after the bug and security passes. Each step names the files it touches, a rough size (S ≈ a day, M ≈ 2–4 days, L ≈ a week or more) and the main risk.

Order, with the reasons:

| # | Step | Size | Depends on |
|---|---|---|---|
| 0 | ~~CI workflow (host tests + `assembleDebug`)~~ (dropped) | — | — |
| 1 | ~~buildSrc convention plugins~~ (done) | S | — |
| 2 | ~~Sync engine + repositories~~ (done) | L | — |
| 3 | ~~`BotScope` unification of dashboard/trade~~ (done with the bottom bar) | — | — |
| 4 | ~~`SettingsRepository` split, drop `:feature:bot → :core:notifications`~~ (done) | M | — (parallel with 2–3) |
| 5 | ~~Voyager → JetBrains Navigation~~ (done) | M | — |

Every step is done or dropped. CI (step 0) was dropped: the local gate before merging into `develop` runs the same build and tests. Step 3 is done: the bottom bar deleted the duplicated screens instead of merging them. Step 5 is done too: every screen was already an `AppRoute`, so it swapped the shells, not the screens.

---

## 0. CI on Forgejo/Gitea Actions (dropped)

Not needed: the project has no runner, and the gate before anything merges into `develop` (CLAUDE.md, "How we work") already runs the build and the Android and iOS unit tests locally. Steps 1–5 went through that gate instead.

---

## 1. buildSrc convention plugins (S, done)

**Done 2026-12-12:** `freqdroid.kmp-base`, `freqdroid.kmp-library` and `freqdroid.kmp-compose` in `buildSrc/src/main/kotlin/` ([building.md → Convention plugins](building.md#convention-plugins)), the JVM target is 17. Host tests were already on in every module, the `androidLibrary` alias was already gone and `lifecycle-process` already had a version ref. What follows is the plan as it was.

There are 8 library modules: `domain`, `core/{local,remote,notifications}` and `feature/{common,bot,dashboard,trade}`. Each one repeats the same block of about 25 lines: the `@file:OptIn(ExperimentalWasmDsl::class)` header, `android { namespace; compileSdk; minSdk; compilerOptions.jvmTarget }`, `iosArm64()`, `iosSimulatorArm64()`, `wasmJs { browser() }` and `commonTest { kotlin.test }`.

- `buildSrc/build.gradle.kts`: add the Kotlin, AGP and Compose Gradle plugins as `implementation` dependencies, reading the versions from `libs.versions.toml`, so the plugins can be applied by id.
- `buildSrc/src/main/kotlin/freqdroid.kmp-library.gradle.kts`: applies `kotlinMultiplatform` and `com.android.kotlin.multiplatform.library`, sets up the targets above from `ConfigData`, and adds `withHostTest {}` and `kotlin-test` (plus `coroutines-test`) to `commonTest` everywhere. That turns host tests on for all modules, not just the 3 that have them today.
- `freqdroid.kmp-compose.gradle.kts`: the above plus the Compose plugins and the 6 Compose dependencies repeated in each `feature/*`.
- The module scripts then shrink to `plugins { id("freqdroid.kmp-compose") }`, a `namespace` and their own dependencies.
- While there:
  - Fix the JVM target, which is 11 against toolchain 21 (§3.9): set `jvmTargetVersion = "17"` once.
  - Drop the unused `androidLibrary` alias.
  - Give `lifecycle-process` a version ref.

Risk: buildSrc changes invalidate the configuration cache and every module's build cache once. AGP's KMP library DSL (`kotlin { android { } }`) is still changing between AGP minors, so keep the plugin thin. Do this right after CI, so the many edits to build files land on a green baseline.

## 2. Shared sync engine + repositories (L)

**Done 2026-12-12:** [design-sync-engine.md](design-sync-engine.md) phases 1–4 (`:domain/sync/SyncEngine`). It replaced the phases below and dropped the generic repository; what follows is the plan as it was.

**Today.** The domain "data sources" (`domain/.../datasource/*`) are DAO and API ports. The orchestration that turns them into fresh data is copied in many places:
- 18 ScreenModels inject `BotStatsRemoteDataSource` directly. 16 of them redeclare `SYNC_INTERVAL_MS` and run their own `LifecycleResumeEffect` loops (17 screens).
- `app/.../sync/BotSyncCoordinator.kt` warms `BotStatsCacheLocalDataSource` every 10 s and 60 s, but it is Android-only (`ProcessLifecycleOwner`) and still uses `runCatching` around suspend calls.
- `MainActivity.onResume` calls `SyncTradesUseCase` separately.
- `app/.../widget/WidgetRefreshWorker.kt` and the iOS `WidgetBridge`, `IosBgPollBridge` and `MainViewController` each run their own fetch→save.
- iOS has no foreground coordinator, so every iOS screen starts cold.
- Some Stats pages (`dashboard/{balance,general,performance,wallethistory}`) still call remote every 30–60 s for bots whose data is already in the cache (§3.2).

**Target.**
- `:domain/repository/` holds one interface per kind, or a single generic one:
  ```kotlin
  interface BotDataRepository {
      fun observe(kind: SnapshotKind, botIds: Set<Long>): Flow<Map<Long, Cached<T>>>
      suspend fun refresh(kind: SnapshotKind, botIds: Set<Long>, maxAge: Duration = Duration.ZERO)
  }
  ```
  - `SnapshotKind` is Balance, General, Performance, Pairlist, PairLocks, WalletHistory, OpenTrades or ClosedTrades.
  - `Cached` carries `value`, `fetchedAt` and `error`.
  - `refresh` dedupes in-flight requests per (kind, bot), the same pattern as the Mutex in the new `core/remote/.../api/BotAuth.kt`, and respects `maxAge`, so two screens asking at once cost one HTTP call.
- The implementation lives in `:core:local` or in a new small `:data` module. It composes `BotStatsRemoteDataSource` with `BotStatsCacheLocalDataSource` and `TradeLocalDataSource`. This is also where `BotStatsRemoteDataSourceImpl` stops reading `BotLocalDataSource` (§3.1).
- `:domain/sync/SyncEngine.kt` (common) is the logic of `BotSyncCoordinator` with no Android types:
  - It is driven by an `AppLifecycle` port (`val isForeground: StateFlow<Boolean>`).
  - Screens declare interest (`engine.focus(kind, botIds, interval)` returns a handle that is released on dispose), and the engine uses the shortest interval anyone wants.
  - Errors use `catch (e: CancellationException) { throw e }`, never a bare `runCatching`.
- The platform side only provides `AppLifecycle`:
  - Android: `ProcessLifecycleOwner` in `app/.../di/FreqDroidApp.kt`.
  - iOS: `UIApplication` did-become-active and will-resign-active notifications in `shared/.../MainViewController.kt`. This gives iOS its coordinator.
  - Web: `document.visibilitychange`.
- Widgets and background tasks call `repository.refresh(...)` rather than hand-rolled loops.

**Phases.**
1. Add `AppLifecycle`, `SyncEngine` and the repository, all covered by commonTest with fakes (the `domain/.../usecase/TradeFakes.kt` style). Move `BotSyncCoordinator`'s loops into the engine and delete it, so Android behaviour doesn't change. Add the iOS lifecycle adapter. (M)
2. Move the Stats pages that still poll onto `observe` and `focus`, one kind per PR: Balance, then General, Performance and WalletHistory. Delete their `SYNC_INTERVAL_MS`. (M)
3. Move `MainActivity.onResume`, `WidgetRefreshWorker`, `WidgetBridge` and `IosBgPollBridge.performTradeSync` onto the engine or repository. Retire `botStatsEntity` / `BotStatsLocalDataSource` (BotsScreen and widgets read the cache instead). (M)
4. ~~Lift the calculations out of composables.~~ Done: the Bot screen's period filtering and stats are pure functions in `trade/overview/OverviewPeriodStats.kt`, tested in `OverviewPeriodStatsTest`.

**Risks.**
- Polling cadence changes are user-visible: the Bot screen's 1 s uPnL must survive as a `focus(..., 1.s)`.
- Retiring `botStatsEntity` needs a migration. Coordinate with the in-flight migration so the numbers don't collide.
- The web target uses in-memory data sources, which must implement the same repository contract. The closed-trade ordering bug there (§3.7) is fixed in the same pass.

## 3. Unify `:feature:dashboard` / `:feature:trade` with `BotScope` (done)

Done another way (December 2026, the bottom bar): the single-bot twins were deleted rather than merged. The Bot screen (`BotOverviewContent(botId)`) has their content, and `:feature:trade` keeps only it. The Stats tab's pages take the scope as `setScope(botId: Long?)` (null for all bots) instead of a `BotScope` type.

Left over: a commonTest per scoped Stats ScreenModel against fakes.

## 4. Split `ThemeState`, drop `:feature:bot → :core:notifications` (M, done)

**Done 2026-12-12**, with two changes to the plan below:
- `SettingsRepository` and its implementation are in `:domain` and bound in `:core:notifications`, not `:core:local`: `:webApp` has no `:core:local`, and the platform default delivery mode and the iPhone extension's mirror moved to `:core:notifications`.
- It reads the values when it's created, as `ThemeState` did, instead of loading them asynchronously. That is a few key lookups, and it avoids the startup risk named below. The setters stay plain functions.

`UiPrefs` (`:feature:common/theme`) holds the UI preferences, and `NtfyTester` and `BotChannelSettings` replace the feature→core edge. See [architecture.md](architecture.md). What follows is the plan as it was.

`feature/common/.../theme/ThemeState.kt` mixes 4 concerns under one `SettingsLocalDataSource`:
- theme (`theme_mode`, `primary_color`)
- chart (`candle_style`)
- notification settings (`ntfy_*`; the ntfy password itself is in `SecureStore`, see below)

It implements domain `NtfySettings` and is bound in `feature/bot/.../di/BotModule.kt` (`single<NtfySettings> { get<ThemeState>() }`). As a result `:core:notifications`, `NtfyPollWorker` and `IosBgPollTask` depend on a UI class at runtime, and all its reads are synchronous SQLDelight calls on first access.

Plan:
1. Add a `:domain/settings/SettingsRepository` with typed `StateFlow`s and suspend setters, implemented in `:core:local` over `SettingsLocalDataSource` and loaded asynchronously. `NtfySettings` becomes a view of it, bound in `:core:local`'s module. (S)
2. ~~Move secrets behind a `SecretStore` port.~~ Done by the credentials work as `SecureStore` in `:core:local/secure` (Android Keystore, iOS Keychain, in-memory on web); bot and ntfy passwords no longer touch SQLite. See [architecture.md → Secrets and auth](architecture.md#secrets-and-auth). `SettingsRepository` (step 1) reads the ntfy password from it, not from the settings table.
3. Shrink `ThemeState` to `UiPrefs` (theme, primary colour, candle style; the nav mode is gone) in `:feature:common`, reading from `SettingsRepository`. Update `App.kt`, `SettingsContent`, `ColourSettingsContent`, `MainScreen` and `ChartContent`. (S)
4. Remove the feature→core edge (§3.5):
   - `NtfySettingsScreenModel` makes raw Ktor POSTs with `ntfyHttpClient` from `core.notifications.di`. Replace them with a domain `NtfyTester` port.
   - `BotChannelSettings.android.kt` uses `BotNotificationChannels`. Replace that with a `NotificationChannelManager` port.
   - Implement both in `:core:notifications`, then delete `implementation(project(":core:notifications"))` and `ktor-client-core` from `feature/bot/build.gradle.kts`. (S)

Risks:
- Key names must stay byte-identical, or users lose their settings.
- `FcmCoordinator`/`NtfyDeliveryCoordinator` (`createdAtStart`) currently get `NtfySettings` synchronously at startup. Make sure the async load emits the persisted value before the first collection acts on it: use `stateIn` with an initial "loading" state, not the defaults.

## 5. Migrate off Voyager (M, done)

Voyager moved from `1.1.0-beta03` to `2.2.21-1.10.3` (Jun 2026, built against Kotlin 2.2.21 / CMP 1.10.3) without code changes. Releases are still rare and trail CMP (the app is on 1.12.2), and it pins old `lifecycle`/`compose` APIs that will block CMP upgrades (§3.9).

What's left of it: every screen is already an `AppRoute` behind `AppNavigator` (`LocalAppNavigator`), and Voyager only runs the stack in Android's `AppNavigation` and the `ScreenModel` lifecycle (`rememberScreenModel`, scoped to each `RouteScreen`). About 28 files import it, most of them `ScreenModel`s. Leaving it swaps the Android adapter and the per-route iOS host, not the screens.

| Candidate | Fit | Cost here |
|---|---|---|
| **JetBrains Navigation Compose** (`org.jetbrains.androidx.navigation`, the multiplatform androidx nav, plus `lifecycle-viewmodel` + `koin-compose-viewmodel`) | Official, follows androidx, covers Android, iOS and wasm. Type-safe `@Serializable` routes, real `ViewModel` + `SavedStateHandle`, deep links built in. Navigation 3 (back stack as a plain list) maps 1:1 onto Voyager's push/pop/replaceAll. | Routes are data classes (most screens already are `data class XScreen(...)`). ScreenModel → ViewModel is mechanical. |
| Decompose | Mature and multiplatform. Logic lives in lifecycle-aware components outside Compose. | Invasive: a `ComponentContext` tree, and every ScreenModel and Koin wiring reshaped. Little gain for a flat stack. |
| Circuit (Slack) | Presenter/UI split, KMP | Opinionated rewrite of every screen. Small KMP community. |
| Appyx, PreCompose | — | Appyx is a niche model. PreCompose is superseded by JetBrains nav. |
| Fork Voyager | Zero migration | We would own an unmaintained library. |

**Recommendation: JetBrains Navigation.** Use Navigation 3 (`org.jetbrains.androidx.navigation3`) if its multiplatform artifacts are stable for the CMP version in use at that point. Otherwise use Navigation Compose 2.9.x with type-safe routes. Check the artifacts' status when this starts.

**Done** with Navigation 3 1.2.0 (stable for CMP 1.13) and lifecycle 2.11's ViewModel, without `koin-compose-viewmodel`: `rememberScreenModel` kept its name and calls `viewModel { koin.get() }`, so content didn't change. Android's `AppNavigation` is a `NavDisplay` over a `SnapshotStateList<StackEntry>` saved as JSON, with a ViewModelStore per entry; the tab roots get a store each in `MainShell` (`TabStores`). iPhone's route controller has its own `ViewModelStore`, cleared when the controller's composition goes. Nothing used `navigator.size` pop detection any more. `ScreenSerializationTest` became `BackStackTest` (commonTest). Later (2026-12-13) the names followed: every `XScreenModel` is an `XViewModel` and `rememberScreenModel` is `rememberViewModel`. Swipe-back tested on the iPhone 17 simulator, process death on Android with "Don't keep activities".

Steps:
1. ~~Introduce `AppNavigator`.~~ Done with the iPhone shell (`:feature:common/navigation`).
2. Convert `ScreenModel` to `androidx.lifecycle.ViewModel` and `koinScreenModel` to `koinViewModel`. This can be done screen by screen while still on Voyager, since Voyager screens can host a `ViewModelStoreOwner`. Prove it on one screen first. (M)
3. Swap Android's `AppNavigator` implementation and `MainScreen`/`AppNavigation` to the new nav host, and the iPhone's per-route host off its one-screen Voyager navigator. Map the `NtfyDeepLinkStore` deep links to routes. (M)
4. Remove the Voyager dependencies from `libs.versions.toml`.

Risks:
- `LaunchedEffect(navigator.size)` pop detection (`docs/conventions.md`) has to become `LifecycleResumeEffect` or a `NavBackStackEntry` lifecycle.
- iOS swipe-back behaviour differs between libraries, so test on a device.
