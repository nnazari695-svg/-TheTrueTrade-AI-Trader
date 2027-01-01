# Conventions & Patterns

## Screens

- A screen is an `AppRoute` (in `:feature:common`, `navigation`) plus a `@Composable XContent(args)`, listed in `RouteContent` (`:feature:bot`). Content has no `Scaffold`, top bar or navigator of its own: it publishes its bar with `ProvideChrome` and navigates with `LocalAppNavigator.current.push(AppRoute.X(...))`. See [architecture.md → Navigation Flow](architecture.md#navigation-flow).
- Business logic lives in an `androidx.lifecycle.ViewModel` named `XViewModel`, never in `@Composable` functions. Get it with `rememberViewModel<MyViewModel>(tag)`, scoped to the route showing it; its coroutines run in `viewModelScope`, and `onCleared` runs when the route goes.
- Use `LifecycleResumeEffect` to start/stop auto-sync on screens that poll data, and to refresh when a pushed screen pops back.

## Sheets

- Use `PlatformSheet`, never `ModalBottomSheet`: it's the native sheet on iPhone and iPad. How it works: [architecture.md → Navigation Flow](architecture.md#navigation-flow).
- Up to 8 options: `SheetSize.Content`, which scrolls itself, so no lazy lists in it. More: `Full` with a search. `Half` for a list looked at beside the screen under it. A list in `Half` or `Full` ends with `LocalBottomBarPadding`.
- On iOS the content is a Compose root of its own: read ViewModels and composition locals outside it and pass them in. Remember what the user picks or types outside it too: App lock takes an open sheet down and builds its content again.
- A text field in a sheet keeps its text in a local `remember` and reports changes from there. Text that goes through the screen's state and back loses letters on iOS when typed fast.
- One sheet at a time: a sheet can't open another.

## State Management

- Each screen has its own `State` data class + `MutableStateFlow` in its `ViewModel`.
- One-shot events (snackbar messages, navigation triggers) use a nullable field in state (e.g. `snackbarMessage: String?`, `navigateToRoot: Boolean`) that is cleared immediately after consumption.
- A screen about one bot takes `botId` as a constructor argument (Serializable, survives process death). The Pairs tab keeps its scope (null for all bots) in `rememberSaveable` and filters its rows with it; the Stats tab keeps its scope in settings (below) and passes it to its ViewModels' `setScope`.
- A user's pick on a screen (a selector chip, a chart's range selector window) is kept across restarts in the settings table, under a key in `ViewStateKeys` (`:domain`, `viewstate`), and read back before the first frame. Per-bot keys go in `ViewStateKeys.forBot`, which `deleteBot` drops. A range selector window is a `ChartWindow` (the times at its edges, null for "first point" / "newest"), never indices, which drift as points arrive; Stats' charts use `SavedChartWindow`.

## Dependency Injection (Koin)

- Each feature module declares its own `module { }` in `feature/<name>/src/commonMain/.../di/<Name>Module.kt`.
- All modules are registered in both `:app` (`FreqDroidApp.kt`) and `:shared` (`MainViewController.kt`).
- Domain interfaces (`BotLocalDataSource`, `TradeLocalDataSource`, etc.) are bound in `:core:local`/`:core:remote` modules, not in feature modules.
- Platform-specific interfaces (`PurchaseManager`, `NtfySubscriber`, `FcmStatus`) are bound in `platformModule()` inside `FreqDroidApp.kt` (Android), `MainViewController.kt` (iOS), and `Main.kt` (Web), because their implementations differ per platform. iOS and web bind `NoOpFcmStatus` from `:core:notifications/commonMain` since FCM is Android-only.
- FCM gotcha: `FirebaseMessagingService` is constructed reflectively by the Firebase SDK, so it can't take constructor params — `FreqDroidMessagingService` implements `KoinComponent` and uses `by inject()` for its collaborators.

## Database (SQLDelight)

- Query files live in `core/local/src/commonMain/sqldelight/.../*.sq`.
- Always order bot lists by `botEntity.sort_order ASC, botEntity.id ASC` — never by `bot_id ASC` alone.
- For closed trades across multiple bots, order by `close_date DESC` — `trade_id` is per-bot and not globally comparable.
- Use transactions (`database.transaction { }`) when a single user action touches multiple tables.
- Schema changes: update the `.sq` file and add the next migration, `migrations/N.sqm` with N = highest existing `.sqm` + 1. `N.sqm` upgrades version N to N+1. SQLDelight derives the schema version from the migration files (highest `.sqm` + 1), so the `version =` line in `core/local/build.gradle.kts` does nothing (it sets `project.version`). Don't bump it.
- Schema snapshots: `schema/N.db` is the full schema at version N. Before adding `N.sqm`, make sure `schema/N.db` (the schema it starts from) is committed, generating it with `./gradlew :core:local:generateCommonMainFreqDroidDatabaseSchema` if needed. `./gradlew :core:local:verifySqlDelightMigration` then applies the migrations to every snapshot and compares the result with the `.sq` files.

## Bot Safety Rules

- The last enabled bot cannot be disabled — the `Switch` is set `enabled = false` when `enabledCount == 1`.
- Deleting the last bot needs no navigation: both shells observe the bots and show Add Bot alone when there are none.
- Enabling a bot triggers `refreshStats()` immediately so its status updates without waiting for the next sync cycle.

## Naming

- Screen files: `<Name>Content.kt` with `@Composable fun <Name>Content(args)` — e.g. `BotComparisonContent.kt`; its route in `AppRoute` and a line in `RouteContent`
- ViewModel files: `<Name>ViewModel.kt`
- State data class: `<Name>State` — defined in the same file as the ViewModel
- SQLDelight query files: match the table entity name — `Bot.sq`, `Trade.sq`, `BotStats.sq`
- Koin module val: `<name>Module` — e.g. `dashboardModule`, `tradeModule`

## Common Pitfalls

- **No `String.format()` in common code** — it's JVM-only. Use string templates or `buildString`.
- **`val` inside `LazyListScope`** — not allowed at the top level of `LazyColumn { }`. Hoist computations outside the `LazyColumn` block.
- **Implicit `it` shadowing** — inside nested lambdas (e.g. `Column { LazyColumn { items { ... } } }`), use explicit parameter names to avoid `it` resolving to the wrong receiver.
- **Missing domain import** — if a `data class` in a ViewModel references `Bot` without importing `com.codeskraps.freqdroid.domain.Bot`, all property accesses cascade as unresolved errors in other files.
