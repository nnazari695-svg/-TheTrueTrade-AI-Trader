# Architecture

## Module Dependency Graph

```
:app (Android)        :shared (iOS)         :webApp (Wasm/browser)
├── :domain           ├── :domain           ├── :domain
├── :core:local       ├── :core:local       ├── :core:remote
├── :core:remote      ├── :core:remote      ├── :core:notifications
├── :core:notifications ├── :core:notifications ├── :feature:common
├── :feature:common   ├── :feature:common   ├── :feature:bot
├── :feature:bot      ├── :feature:bot      ├── :feature:dashboard
├── :feature:dashboard├── :feature:dashboard ├── :feature:trade
├── :feature:trade    ├── :feature:trade    └── :feature:backtest
└── :feature:backtest └── :feature:backtest

:feature:bot        → :feature:common, :feature:dashboard, :feature:trade, :feature:backtest, :domain
:feature:dashboard  → :feature:common → :domain
:feature:trade      → :feature:common → :domain
:feature:backtest   → :feature:common → :domain
:core:local         → :domain
:core:remote        → :domain
:core:notifications → :domain
:core:analytics     → :domain   (used by :app and :shared's iosMain only)
```

`:core:analytics` (Android and iOS, no Wasm: UmamiLib has none) holds the usage stats client
(`UmamiUsageStats`, bound to `:domain`'s `UsageStats` by `analyticsModule(debug)`), the generated
GlitchTip DSN (`CrashSettings`) and Android's `CrashReporting`. `:webApp` binds `UsageStats.NoOp`.
The iOS app starts crash reporting in Swift (`CrashReporting.swift`, through `:shared`'s
`CrashReportingBridge`). See [crash-reporting.md](crash-reporting.md).

> **Note:** `:webApp` does not depend on `:core:local`: the SQLDelight `WebWorkerDriver` requires async mode, which is incompatible with the project's synchronous schema. Bots and settings are kept in the browser's localStorage (`WebBotLocalDataSource`, `WebSettingsLocalDataSource`), passwords encrypted (`WebSecretStore`, see [Secrets and auth](#secrets-and-auth)); trades, stats, notifications and plot configs are in memory and fetched again after a reload. Notifications are stubbed.

> **Web:** it ships as freqdroid.com/app and as a download with a Dockerfile ([web-release.md](web-release.md)). Common code doesn't use `Dispatchers.IO`, which Kotlin/Wasm lacks. See [building.md](building.md#web-kotlinwasm).

Features **never** import from `:core`. All data access goes through domain interfaces injected via Koin. Settings → Notifications' Test button goes through `NtfyTester` and the channel buttons (one per bot, or the shared All bots channel while alerts are grouped) through `BotChannelSettings` (both in `:domain/ntfy`, implemented in `:core:notifications`; `BotChannelSettings` is bound on Android only, by `:app`). `:core:notifications` builds its own Ktor client and does not depend on `:core:remote`.

**Settings.** `SettingsRepository` (`:domain/settings`) holds them as `StateFlow`s over `SettingsLocalDataSource`, and is also the `NtfySettings` that `:core:notifications` reads. It's bound in `notificationsModule`, which every platform loads, because the platform's default delivery mode and the iPhone extension's copy of "one group for all bots" live there. It reads every value when it's created, so `FcmCoordinator` and `NtfyDeliveryCoordinator` (`createdAtStart`) see the stored values at once. `UiPrefs` (`:feature:common/theme`) types the UI's own preferences (theme, colour, chart style and scale, time zone, chart markers) over its strings; their keys and stored values must stay as they are.

See [tech-stack.md](tech-stack.md) for the full list of libraries and frameworks used.

## Module Details

Every module except `:app` and `:webApp` applies `kotlinMultiplatform` plus `androidKmpLibrary` (`com.android.kotlin.multiplatform.library`); the UI modules also apply `composeMultiplatform` and `composeCompiler`. The library modules get them through the buildSrc convention plugins `freqdroid.kmp-base`, `freqdroid.kmp-library` and `freqdroid.kmp-compose` ([building.md → Convention plugins](building.md#convention-plugins)).

| Module | Plugins | Purpose |
|--------|---------|---------|
| `:app` | `androidApplication`, `composeCompiler`, `googleServices` | Android `MainActivity`, Koin init, home-screen widget |
| `:shared` | `kotlinMultiplatform`, `androidKmpLibrary`, Compose | iOS Koin init, the native shell's Kotlin side (`IosShell.kt`: a `ComposeUIViewController` per route, `BridgeNavigator`, `IosShellState`), `FreqDroidKit` framework, what the iPhone widgets show (`IosWidgetSnapshotWriter`, below) |
| `:webApp` | `kotlinMultiplatform`, Compose (wasmJs only) | Wasm/browser entry point, `ComposeViewport`, bots and settings in localStorage, the rest in memory |
| `:domain` | `kotlinMultiplatform`, `androidKmpLibrary` | `Bot`, `Trade`, `BotStats`, data source interfaces, use cases |
| `:core:local` | `kotlinMultiplatform`, `androidKmpLibrary`, `sqldelight` | SQLDelight database, implements domain interfaces |
| `:core:remote` | `kotlinMultiplatform`, `androidKmpLibrary` | Ktor client, FreqTrade REST DTOs, implements domain interfaces |
| `:core:analytics` | `kotlinMultiplatform`, `androidKmpLibrary` | Crash reports (Sentry Android SDK to GlitchTip, the DSN generated from `secrets.properties`) and usage stats (UmamiLib). Android and iOS only; see [crash-reporting.md](crash-reporting.md). |
| `:core:notifications` | `kotlinMultiplatform`, `androidKmpLibrary` | Push notifications: `NtfySubscriber` impl (ntfy via Ktor stream + OS notify APIs) and the push relay client: `FcmRegistrar`, `FcmRelayClient`, `FcmCoordinator` in common code behind `PushKeyStore` / `PushTokenSource`; Android's FCM side (`FreqDroidMessagingService`, `FcmCrypto`, `FcmKeyStore`) in androidMain; the iPhone side in `:shared` (`push/`) and Swift (`PushPlatform.swift`, the `NotificationService` extension). Relay ops in [push-relay.md](push-relay.md). |
| `:feature:common` | `kotlinMultiplatform`, `androidKmpLibrary`, Compose | The navigation contracts (`AppRoute`, `AppNavigator`, `ScreenChrome`/`ProvideChrome`, `rememberViewModel`, Android's `MaterialRouteChrome`), theme, `CandlestickChart`, `TabChipRow`/`TabPager`, the trade and bot-control action handlers, shared composables, and the screens both feature modules push (below) |
| `:feature:bot` | `kotlinMultiplatform`, `androidKmpLibrary`, Compose | `RouteContent` (every route's content), `RouteHost`, Android's `AppNavigation` and `MainShell` (the bottom bar), bot management, settings (below) |
| `:feature:dashboard` | `kotlinMultiplatform`, `androidKmpLibrary`, Compose | The Bots, Pairs and Stats tabs (all bots, or one through the bot chips or the scope dropdown), chart, logs, notifications (below) |
| `:feature:trade` | `kotlinMultiplatform`, `androidKmpLibrary`, Compose | The Bot screen, `BotOverviewContent(botId)` (below) |
| `:feature:backtest` | `kotlinMultiplatform`, `androidKmpLibrary`, Compose | The Backtest tab's list and the run form (below; an opened result is in `:feature:dashboard`); [plan-backtest.md](plan-backtest.md) has what comes next |

### Trading bots and backtest servers

A saved `Bot` has a `BotKind`, from `runmode` in `/show_config`: `TRADING`, or `BACKTEST` for `freqtrade webserver`, which refuses every trading call with a 503. Add / Edit Bot asks on Test Connection and on Save (5 s at most; a server that doesn't answer is saved as a trading bot); saving only a new name or colour doesn't ask.

`BotLocalDataSource.observeBots()`, `getBots()` and `getEnabledBots()` are **the trading ones only**, so sync, totals, alerts and widgets never see a backtest server. Ask `observeAllBots()` / `getAllBots()` for both: first run, Settings → Bots, the Backtest tab, a forgotten PIN. A server started again in the other mode is never moved on its own: Settings → Bots (an offline bot that answers as a webserver) and the Backtest tab offer it, and `SetBotKindUseCase` does it, which drops what was cached from it.

### An opened backtest

A saved result opens on the Stats pages, and they don't know it: `BacktestSession` (`:feature:dashboard`, `backtest`) is **an isolated Koin in which the result is the only bot**. It has a made-up bot (`BACKTEST_BOT_ID`, -1), the result's trades and fills in memory, FreqTrade's own figures in the stats cache, a `SyncEngine` with nothing to fetch, and settings under a `backtest_` prefix (`BacktestSettings`; the period and the charts' windows are forgotten with the result). `rememberViewModel` then builds the same ViewModels from it.

- What a page says differently of a backtest hangs on `LocalBacktest`, null for bots. A new Stats page needs its ViewModel in `BacktestSessionTest`, and to ask: does it use the current time? A result's "now" is its end (`toMs`), and its last day `lastDayMs`, as most end at a midnight. Periods are resolved with `StatsPeriod.endingAt` before a ViewModel sees them.
- `BacktestResults` (`:domain`) fetches results and keeps the last two, shared by the result, a row and a trade opened from it. It also remembers each opened run's profit, which FreqTrade's list doesn't have.
- `BacktestDataSourceImpl` (`:core:remote`) turns FreqTrade's report into the app's models. The equity by the candle comes in a second call and is thinned (`thinned`), keeping each stretch's high and low.

**Its pair chart** (`BacktestChart`) is the bots' `ChartViewModel` with a `ChartRun`: candles from `BacktestResults.candles`, and no refresh. `RunPosition` says which stretch it opens on, and `ChartBody` keys the chart on that place, so going to another trade starts a new one. From there `RunWindow` follows the pan: it fetches candles ahead of the view and lets go of those far behind, and ChartLib's `slidingWindow` keeps the view in place while they change ([plan-backtest.md](plan-backtest.md)). The indicators shown are kept as a template of the backtest server's named `@chart/<strategy>` (`StrategyPlots`), which every template list leaves out.

**Running one**: `BacktestRunner` (`:domain`, a singleton with its own scope) starts a backtest through `BacktestJobDataSource` and asks after it every second, only while the app is in front, until it ends; its `runs` say per server how it's doing or how it ended. It reads only the file and the profit from the final answer; the result is then fetched as any saved one. The form (`BacktestForm`, `:feature:backtest`) turns into a request in `toRequest`, and `problems` says what's wrong with it. What FreqTrade's API does unasked is in [plan-backtest.md](plan-backtest.md#running-as-built-phase-3).

**Downloading candles**: `CandleDownloader` is the same for `CandleDownloadDataSource` (`ServerJobFollower` is what both share: asking every second in front, and what a lost connection or server means). A download is up to two of the server's jobs, newer candles and then older ones, and what's left of it is in the settings (`ViewStateKeys.candleDownload`), so the app can be closed in between. It ends by asking what's there, as FreqTrade only logs a pair it couldn't get.

**Rows' figures** (`rowFigures`, `:domain`) are FreqTrade's `_generate_result_line` worked out from the trades, so a period has them too; `RowFiguresTest` has FreqTrade's own numbers. Only a backtest's `PerformanceViewModel` gets them (`RunTrades`).

**Compare** (`BacktestCompareViewModel`) isn't in such a Koin: it reads the results and the bots' cache side by side, one result at a time, keeping only each one's trades and figures. The figures are `Compared.over(days)` and the days `sharedDays()` (`:domain`, `backtest/Comparison.kt`); the table and what differs are `compareRows` and `settingDifferences` (`CompareTable.kt`). A bot and a backtest of its strategy also get their trades paired up (`matchTrades`, `:domain`; `CompareTrades.kt`). A bot's settings are named as a backtest's (`botSettings`, `settingsUsed` in `BacktestDto`): rename one in both.

### A bot's chart between candles

**A chart's newest candles** (`LiveCandles.kt`): FreqTrade sends closed candles only, so `ChartViewModel.followPrice` makes the one still forming from the open trade's current rate (the `OpenTrades` cache, on a 5 s focus). They're in `ChartState.live`, apart from the bot's own `candles`; `drawnCandles` and `drawnIndicators` join them, with the count unchanged, as ChartLib drops the pan when it changes. A pair with no open trade has no rate in the API.

**Other timeframes and pairs** (`ChartCandles` in `:domain`, `ChartViewModel.show`): the chart's candles are the strategy's own or one
of `ChartState.others`. A bot's are of three kinds (`toOtherCandles` in `InformativeCandles.kt`, `:core:remote`): what its
strategy merged into its columns (`columnGroups` finds them, rebuilt one per date), its other whitelisted pairs with their own
indicators (`isAnalysed`), and longer timeframes made of a pair's own candles (`toLongerCandles`, from 25 of them). A backtest's come from the server's disk without a strategy: `ChartRun.on` is the same run in
that timeframe, so its window slides as before. `PlotConfig.carriedTo` says which indicators go along.

**Two charts** (`TwoCharts.kt`): `Charts` puts a second chart below or beside the first when the window's smaller side is 600 dp
(no phone) and each gets at least 320 × 200 dp. It's a second `ChartViewModel` that follows the first one's state (`follow`: pair,
indicators, `others`) and shows its own pick of candles; its zoom and pane heights aren't kept. The two can't share a time axis, so
`ChartLink` ties them by time over ChartLib's `ChartViewState`: the second marks and keeps in view what the first shows, and a
drag of the second moves the first by as much time. In a backtest either is brought to another place of the run (`lookAt`) when
the other goes past the candles it holds. The first chart is `movableContentOf`, so changing the layout keeps its pan.

### Home-screen widgets

`:feature:common`'s `widget/` decides what a widget shows on both platforms: `widgetContent` (the figures), `WidgetTexts` (the wording) and `widgetPalette` (the colours). `RefreshWidgetsUseCase` (`:domain`) fetches it in the background.

- **Android:** Glance, in `:app` (`widget/`), refreshed by `WidgetRefreshWorker` every 15 minutes, or about every hour while the screen is off (`isWidgetRefreshDue`), and after a relay push (`PushWidgetRefresh`).
- **iPhone and iPad:** `iosApp/FreqDroidWidget`, SwiftUI. It doesn't link `FreqDroidKit`: the app writes a `WidgetSnapshot` as JSON to the app group (`IosWidgetSnapshotWriter`) and `WidgetSnapshot.swift` decodes it, so a field changes in both. `BackgroundRefresh.swift` queues the app's one background refresh, shared with the ntfy poll; a relay push wakes the app for one too (`content-available`). The simulator can't run it; check it on a device.

### Screens

Every screen is an `AppRoute` with a `@Composable` content function, picked in `RouteContent`
(`:feature:bot`). Content has no top bar or navigator of its own: it publishes its bar with `ProvideChrome`
and navigates with `LocalAppNavigator.current.push(AppRoute.X(...))`.

| Module | Package | Content (route) |
|--------|---------|---------|
| `:feature:common` | `screens/tradedetail` | `TradeDetailContent` (`TradeDetail(botId, tradeId)`) |
| | `screens/trade` | `TradeContent` (`Trade(botId, pair, tradeId, mode)`): force entry / exit form |
| | `screens/botconfig` | `BotConfigContent` (`BotConfig(botId)`): the bot's running config |
| `:feature:bot` | `main` | `RouteContent`, `RouteHost`, and Android's `AppNavigation` (with `BackStack.kt`) and `MainShell` |
| | `bots`, `botsetup` | `ManageBotsContent` (`ManageBots`), `BotSetupContent` (`BotSetup(botId?)`) |
| | `settings` | `SettingsContent`, `NtfySettingsContent`, `BotChannelsContent`, `ColourSettingsContent` (a route each) |
| `:feature:dashboard` | | Tab roots: `BotComparisonContent` (in the `Bots` route, in `botcomparison`), `PairsContent` (`Pairs`: search, bot chips, every bot's whitelist and open-trade pairs), `StatsContent` (`Stats`, chips: `SummaryPage`, `BalancePage`, `ProfitOverTimePage`, `CumulativeProfitPage`, `WalletHistoryPage`, `ProfitDistributionPage`, `TradesLogPage`, `TimingPage`, `PerformancePage`, and in `insights` `CalendarPage`, `ExcursionsPage` (Best / worst), `MarketPage`, `WhatIfPage` and `LongShortPage`, which is only there when a bot in view can short (`statsPages`); on a wide window a grid of them all first, `StatsDashboard`). Pushed: `ChartContent` (`Chart(botId, pair)`, with `IndicatorsSheet`: the bot's indicators and templates, no route of its own), `LogsContent` (`Logs(botId)`), `NotificationsContent` (`Notifications(botName?)`), `PerformanceRowContent` (`PerformanceRow(tab, label, botId?, period, currency)`: a Performance row's cumulative chart, stats and trades, in the Stats scope and period it was opened with) |
| `:feature:trade` | `overview` | `BotOverviewContent(botId, isHome)` (`Bot(botId)`): everything about one bot |
| | `backtest` | `BacktestResultContent` (`BacktestResult(serverId, file, strategy)`), `BacktestRowContent` (`BacktestRow`), `BacktestTradeContent` (`BacktestTrade`), `BacktestChartContent` (`BacktestChart`): an opened backtest, above; `BacktestCompareContent` (`BacktestCompare(runs, botId?)`): up to four backtests and bots side by side |
| `:feature:backtest` | | `BacktestContent` (`Backtest`), a tab root: the backtest servers and their saved runs; `BacktestNewContent` (`BacktestNew(serverId, botId?, fromMs?)`): the form that runs one; `BacktestCandlesContent` (`BacktestCandles(serverId)`): the server's candles, and downloading more |

## Navigation Flow

Two shells over the same routes. Content (commonMain) has no `Scaffold`, top bar or navigation library; the shell (per platform) owns the stack, the bars, transitions and back:

```
Android (and web): AppNavigation, one Navigation 3 back stack (NavDisplay)
├── no bots → Add Bot alone (a stack of BotSetup()); the first saved bot brings the tabs
└── MainShell (Compose bottom bar, hides while a list scrolls down; 600 dp wide and up, a rail
        beside every screen instead, MainRail, and the web caps screens at 840 dp in the middle)
        ├── Bots   → BotComparisonContent (🔔, ⚙ → Settings → Bots)
        │            exactly one enabled bot → BotOverviewContent(id, isHome)
        ├── Pairs  → PairsContent (no bar: search, All / one chip per bot)
        ├── Stats  → StatsContent (no bar: All / one pill per bot that scrolls away, pinned chips: 13, and Long / Short when a bot can short; wide: a grid of cards)
        └── Backtest → BacktestContent, only while a backtest server is saved; with nothing else saved the app opens on it
                     and the other three say there are no trading bots
    every other route is pushed over the bar as a StackEntry
    web: the stack and the tab follow the browser's history (BrowserNavHistory, below)

iPhone and iPad: ContentView.swift (SwiftUI)
├── no bots → a NavigationStack with Add Bot
└── TabView (Bots, Pairs, Stats), a NavigationStack per tab; each route is a
    ComposeUIViewController (IosShellKt.makeRouteController) with its own ViewModelStore
    regular width (iPad, the opened iPhone Duo): a list's detail beside it (NavModel.detail)
```

- Android draws each route's chrome as a Material top bar (`MaterialRouteChrome`), iPhone as the native bar and toolbar (`PathRouteView`).
- **Wide windows** (`RailMinWindowWidth`, 600 dp: tablets, a landscape phone, a browser): `AppNavigation` measures the window (`BoxWithConstraints`), sets `LocalWideShell`, and draws `MainRail` to the left of the whole stack, so it stays on pushed screens too; picking a tab there pops to the tabs. Under the tabs the rail has Settings (`openSettings`, pushed over what's open), so with it no bar has the ⚙, and the 👁 is only on the Bots tab's own screen, not on a bot opened from the list (`LocalWideShell`, `:feature:common`). The iPad has no rail and keeps both. `MainShell` then has no floating bar and provides no `LocalBottomBarPadding`, so the tab roots take the Scaffold's insets as a pushed screen does; the content consumes only the rail's start inset. `AppNavigation(maxContentWidth)` (840 dp on the web) keeps the screens that wide in the middle (`ContentColumn`).
- **Two panes** (`TwoPane.kt`): with 840 dp beside the rail (`TwoPaneMinWidth`, a 400 dp list and a detail at least 440 dp: a tablet in landscape, a desktop browser, the opened iPhone Duo), `NavDisplay`'s `PaneSceneStrategy` draws the top route beside the one under it when it's that one's detail (`isDetailOf`: the bot list or the one-bot home → a bot, its trades, chart, logs, config; Pairs → a chart; a bot → the same; Notifications → a trade; Settings → its pages). The stack is unchanged (back closes the detail, except a tab's own, below); only the drawing differs, and each entry keeps its state across scenes. The list pane is 400 dp until its divider is dragged (`listSplit`: 320 to 480 dp, the detail keeping 440, and a bot beside it staying the workspace or not as it is with the list at 400; one width for every list, in `UiPrefs`) and gets a `ListPaneNavigator`: a detail it opens replaces the one shown, and its back leaves the list too. Each pane is capped at `maxContentWidth` (`ContentColumn`, in the scenes now), except a chart, which takes all the list leaves (`detailFillsWidth`). With room for two panes (`LocalPanesFit`) Bots (with several bots) and Pairs always keep a detail beside their list (`KeepDetailOpen`): the one last shown, else the first row's; a deleted or disabled bot's gives way to the first. That tab's own detail (`isTabDetail`: a bot on Bots, a chart on Pairs) has no back arrow (`LocalPaneStaysOpen`), its scene has no `previousEntries`, so back is `MainShell`'s (Pairs to Bots) or leaves the app, and on the web it shares the root's history entry (`NavSnapshot.detailWithRoot`; the root's own entry would reopen it and trap the browser's back). What it opens (a trade, the order form) takes the list's place, and that one's back brings the list and the same detail; on the iPad, where the detail goes on the path meanwhile, `NavModel.restoreTabDetail` does.
- **Bot workspace**: a bot's screen (`isBotScreen`: a bot, or the one-bot Bots tab) at least `BotWorkspaceMinWidth` (900 dp, `:feature:common`'s `BotWorkspace.kt`) wide is FreqUI's Trade page in panes: `BotOverviewContent` draws the summary in a 340 dp column, the chart (`:feature:dashboard`'s `ChartPanel`, given by `RouteContent` as `chartPanel`, as `:feature:trade` doesn't see the dashboard) with the trade tabs under it. Each column has its own bar on one row: the bot's over the summary (`PaneBar`; the screen hides the route's with `ScreenChrome.hidden()`), the chart's over the chart, as high (`PaneBarHeight`). That's where `MaterialRouteChrome` provides `LocalPaneBar`; the iPad doesn't, and keeps its navigation bar over both. A pair from the Pairs tab shows on that chart in place (`ChartViewModel.showPair`); a trade shows its pair there and is pushed. `PaneSceneStrategy` doesn't cap a workspace, and with `WorkspaceWithDetailMinWidth` (1182 dp: beside a detail the chart may be 400 dp, `BotWorkspaceMinWidthBesideDetail`, which `BotOverviewContent` uses when `LocalPaneDetail` is set) puts what it opens on its right, 440 dp until dragged, the workspace staying (a chart, or a bot over the one-bot tab, falls back to the plain panes). Its two dividers (summary | chart, chart / trades) can be dragged (`ResizablePanes`; a double tap resets), within `workspaceSummarySplit` and `workspaceChartSplit`: with less than `MinPaneTravel` (80 dp) to move there's no grip and the pane is its default, as the summary is below 941 dp, or 781 dp with a detail beside. The sizes are in `UiPrefs`, the summary's in dp and the chart's as a part of the height. The widths above count with the defaults, so a drag never changes the layout. What opens on its right, or the order form beside a chart, has one too (`detailSplit` in `TwoPane.kt`: 440 dp, 360 to 640, the workspace keeping its narrowest): `PaneScene` draws it with `ResizablePanes`, the iPad with `PaneDividerHandle` in `ContentView.swift` by the same rule (`IosPanes.detailSplit`).
- **Stats grid**: with 600 dp (`statsGridColumns`: two columns, three from 960 dp) the Stats tab is `StatsDashboard`, key figures and a card per stat (`StatsCard`, laid out by `statsGridRows`), under the pinned bot pills. A card opens its page over the grid (`StatsPages` with a back arrow; state in `StatsContent`, not a route, so the web's browser Back leaves the tab). The cards share the pages' ViewModels, show the whole history whatever a page's range selector is on, and sync only while on screen, except the bots' info and balance for the key figures. An open card lasts for one visit to the tab (`LocalTabVisit`: from `MainShell`, on iPad from `NavModel.visit`): coming back from Bots or Pairs shows the grid, a rotation keeps the card. A window that widens stays on the page it showed. Full size, the pages of text and tables are at most 840 dp wide.
- **iPad and the opened iPhone Duo** (a regular width size class; not the height, as the opened Duo is compact in height; iPhones are compact wide even in landscape): SwiftUI draws the panes itself, with the same rules (`PaneRules` in `TwoPane.kt`: `panesFor`, `isWorkspace`; `IosPanes` in `IosShell.kt` for Swift). A push from a screen that `panesFor` puts beside it doesn't go on the tab's path: `NavModel.detail` holds it next to the entry that opened it (`detailOwner`, the root's `rootID`), and `PathRouteView` draws the screen (a list as wide as `listSplit` says, or flexible as the workspace) and a `DetailPane` (its own bar: close, title, actions) in one `HStack`, the screen first so its Compose controller survives a layout change. Another detail from the list replaces it; a push from the detail makes it a screen of its own on the path, and what it opens goes beside or over it; the list's back closes both; a width with no room for two panes (Split View, the Duo folded) moves the detail onto the path. A lone screen is at most 840 pt in the middle, except what `IosPanes.fillsWidth` names (the workspace, a chart, Stats, Add Bot). On a large screen the tab bar floats at the top, so the navigation bar is never hidden there (`barHidden` only applies on an iPhone), or the tab bar would cover Pairs' search and Stats' chips. A compact width (an iPhone upright, the folded Duo) keeps one screen at a time.
- Android's tab roots are drawn by `MainShell` (`RouteHost(route)` inside a `SaveableStateHolder`, so each tab keeps its scroll), never pushed. Back on Pairs or Stats goes to Bots first.
- Routes take their bot as an argument (`botId`); the shell draws the back button.
- **Web: the address bar and the browser's history.** Each route has an address (`AppRoute.path` / `routeFromPath` in `RoutePath.kt`: `#/pairs`, `#/bot/3/chart?pair=BTC%2FUSDT`) and a tab title (`AppRoute.title`). `AppNavigation` asks `platformNavHistory()` (null on Android and iOS) where the main stack starts and keeps it in step (`NavHistory.wasmJs.kt`, logic in `HistorySync`, tested with a fake history): a push is a history entry, the app's back goes back in the history, the browser's back and forward and a typed address change the stack, and each entry keeps its whole stack and tab (`NavSnapshot`, JSON in `history.state`), so a reload comes back to the same screens. A link to a screen opens it over the Bots tab. The selected tab lives in `AppNavigation` (`LocalSelectedTab`) for that, and for deep links.
- Deep links (ntfy, widget) go to the Bots tab with nothing pushed, then push: in `AppNavigation` on Android, through `IosShellState.observeDeepLinks` on iPhone. Content never changes tabs.
- **Chrome.** `ScreenChrome(title, subtitle, items, barHidden)` with `ChromeAction` (icon, label, badge, enabled, destructive) and `ChromeMenu` (entries can be checked, destructive, or start a section). `ChromeHolder` keeps the newest handlers and republishes only when what shows changed (equality ignores lambdas, so live screens don't rebuild the toolbar every frame). Swift gets it flattened (`IosChrome`, SF Symbols from `sfSymbolFor`).
- **ViewModels** are `androidx.lifecycle.ViewModel`s from `rememberViewModel<T>(tag)` (Koin builds them), kept in the `ViewModelStore` of the route showing the content: on Android the back stack entry's (`rememberViewModelStoreNavEntryDecorator`), or for a tab root its own store in `MainShell`'s `TabStores`; on iPhone the route controller's, cleared when SwiftUI pops it. `onCleared` is where a model lets go. The Bots tab's one-bot case tags the Bot screen's model by bot.
- **Android** gives each pushed `StackEntry` a random id (the same route can be on the stack twice, each with its own state and models). Routes are `@Serializable`, and the stack is saved as JSON (`BackStackSaver`), so it comes back after process death. `LocalRouteCanPop` tells `MaterialRouteChrome` whether to draw a back arrow.
- **Insets.** Content applies none. Android's `MaterialRouteChrome` Scaffold does (`tabRootWindowInsets()`); iPhone's SwiftUI host does, ignoring the bottom only on tab roots, whose lists pad their end by `LocalBottomBarPadding`. The keyboard is SwiftUI's too: it ends the route there, so `makeRouteController` turns off Compose's own lift (`OnFocusBehavior.DoNothing`) and `PlatformRouteChrome.ios.kt` consumes the `ime` inset, which makes a content's `imePadding()` nothing on iPhone; Android and the web need it.
- **Sheets** are `PlatformSheet` (`:feature:common`, `navigation`): Material's `ModalBottomSheet` on Android, desktop and web, SwiftUI's `.sheet` with a native title bar on iPhone and iPad. There a `NativeSheet` carries title, size, action and content as snapshot state to `SheetHost` in `ContentView.swift`, which shows it in a transparent Compose root of its own (`IosShellKt.makeSheetController`).
  - *One host*, at `RootShell`, for the front tab. A sheet belongs to the screen that opened it (the path entry, the tab's root or the detail pane) and is hidden while that screen isn't showing, so a deep link over an open sheet works, and Back brings it back.
  - *Height.* `Content` is as tall as Compose measures; `Half` and `Full` are detents, and `SheetScroll` hands a drag past the content's edge to the sheet. Their lists run behind the home indicator and pad their end by `LocalBottomBarPadding`.
  - *App lock.* UIKit draws a sheet above the lock screen, so an open one is taken down while locked and comes back after, with its own `LockCover` for the app switcher.
  - Still Compose everywhere: menus, alert dialogs and the chart's own settings sheets (`ChartStyleSheet`, `IndicatorsSheet`).
- **Android's bar floats:** `FloatingTabBar` in `MainShell.kt`, a centred opaque pill 12 dp above the system bar that slides away while a list scrolls down.
- **Theme.** Each iPhone screen is its own Compose root wrapped in `App {}`; `UiPrefs` is a Koin singleton, so a colour change reaches every live root.
- **Usage stats:** `TrackRoutePage` counts a route's `page` each time it starts (shown, back to it, back to the app); page names are tested in `RoutePagesTest`.

## Key Domain Models

| Model | Key Fields |
|-------|-----------|
| `Bot` | `id`, `name`, `apiUrl`, `username`, `password` (read from `SecureStore`, never from SQLite), `needsCredentials`, `isEnabled`, `sortOrder` |
| `BotStats` | `bot`, `status`, `openCount`, `maxCount`, `totalTrades`, `openProfitAbs`, `closedProfitAbs`, `balance`, `stakeCurrency`, `winningTrades`, `losingTrades`, `isLive` |
| `Trade` | `botId`, `tradeId`, `pair`, `openDate`, `closeDate`, `openRate`, `closeRate`, `profitAbs`, `profitRatio`, `isOpen`, `leverage`, `isShort`, `enterTag`, `exitReason` |
| `PlotConfig` | `id`, `name`, `mainPlot: Map<String, IndicatorConfig>`, `subplots: Map<String, Map<String, IndicatorConfig>>`, `botId` (a template's bot; null for one saved before templates were per bot). Edits (`Panel`, `withIndicator`, `withoutIndicator`, `visible()`, `columns`) and indicators (`groupByTag`: columns of one tag, such as macd, macdsignal and macdhist; `groups`) in `PlotConfigEdits.kt` |
| `IndicatorConfig` | `color`, `type: ChartType (LINE/BAR/SCATTER)`, `fillTo`, `lineStyle`, `lineWidth`, `hidden` (kept in the set and fetched, not drawn) |
| `BotStatus` | `ONLINE` / `OFFLINE` / `UNAUTHORIZED` |
| `BotApiVersion` | Bot's `api_version` from `/show_config`; `supports(ApiFeature)` gates newer endpoints (e.g. `/historic_balance` needs 2.48) |

## Database Schema Notes

Tables (one `.sq` file each in `core/local/src/commonMain/sqldelight/.../db/`):

| Table | File | Holds |
|-------|------|-------|
| `botEntity` | `Bot.sq` | Configured bots (URL, username, enabled, order). No password column |
| `botStatsCacheEntity` | `BotStatsCache.sq` | JSON snapshots per `(bot_id, kind)` for cache-first screens, written by `SyncEngine`'s fetchers; the `status` kind is whether the last general-info fetch reached the bot (Bots tab, widgets via `ObserveBotStatsUseCase`). `botStatsEntity` was dropped in migration 13 |
| `tradeEntity` | `Trade.sq` | Synced open and closed trades |
| `tradeOrderEntity` | `Trade.sq` | Fills (orders) flattened from trades, PK `(bot_id, trade_id, order_id)` |
| `plotConfigEntity` | `PlotConfig.sq` | Indicator templates, per bot (`bot_id` NULL: offered on every bot) |
| `chartPlotEntity` | `PlotConfig.sq` | The indicators each bot's chart shows, PK `bot_id` |
| `notificationEntity` | `Notification.sq` | Notification history, unique on `ntfy_id` |
| `settingsEntity` | `Settings.sq` | Key/value app preferences (`SettingsRepository`, `UiPrefs`, chart screens) |

- `botEntity.sort_order` — user-defined display order; all bot list queries order by `sort_order ASC, id ASC`.
- `tradeEntity` primary key is `(bot_id, trade_id)` — trade IDs are scoped per bot, not globally unique.
- Closed trade queries use `ORDER BY close_date DESC` (never `trade_id DESC` across bots).
- Paginated queries (`selectClosedByBotPaged`, `selectClosedAllBotsPaged`) use `LIMIT ? OFFSET ?`.
- `plotConfigEntity` and `chartPlotEntity` store `main_plot` and `subplots` as JSON text columns (serialized via `kotlinx.serialization`). A bot's chart starts from its `chartPlotEntity` row, else the plot config once picked for every chart (`selected_plot_config_id`), else the strategy's `plot_config`; the row is written only when the user changes the set. Subplot heights are per bot too (`chart_subplot_heights_<botId>` in `settingsEntity`).
- Deleting a bot, or editing its `apiUrl`, deletes its trades, fills and cache rows in one transaction; deleting it also drops its templates, its chart's indicators, its subplot heights and its saved screen picks (`ViewStateKeys.forBot`).
- Migrations and schema snapshots: see [conventions.md](conventions.md#database-sqldelight).

## Secrets and auth

- **Secrets never go in SQLite.** Bot passwords (`bot_password_<id>`) and the ntfy password live behind the `SecureStore` port in `:core:local/secure`, bound in each `platformModule()`:
  - Android: `AndroidKeystoreSecureStore`, AES-GCM with a non-exportable Keystore key, ciphertext in the `freqdroid_secrets` prefs.
  - iOS: `IosKeychainSecureStore`, `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`.
  - Web: `WebSecretStore` (`:webApp`), AES-GCM with a non-extractable WebCrypto key kept in IndexedDB, ciphertext in localStorage (`freqdroid.secret.<name>`, the name bound as additional data). Decrypted into memory before the app starts. Without IndexedDB or WebCrypto (some private windows) secrets stay in memory, and bots come back with `needsCredentials`. A script running on the page could still have the browser decrypt them.
- **Migration from older installs.** `LegacyCredentialMigrator` runs when the database is created (`localModule`) and moves pre-v8 plaintext rows into `SecureStore`.
- **Unreadable passwords.** If a password can't be read back (Keystore key lost, restore to another device), the bot gets `needsCredentials = true`. It shows as `UNAUTHORIZED` until the user re-enters the password.
- **Backups.** Android backup is off (`allowBackup="false"`). `data_extraction_rules.xml` also keeps `freqdroid.db`, `freqdroid_secrets` and `freqdroid_fcm` out of device-to-device transfer.
- **FreqTrade auth** is JWT (`core/remote/.../api/BotAuth.kt`):
  - Each API method calls `botAuth(baseUrl, username, password)`, and `BotAuthManager` logs in once via `/token/login`, then sends `Bearer`.
  - On a 401 it refreshes or logs in again and retries once.
  - It falls back to Basic for bots without the login endpoint.
  - Tokens are held in memory only.
  - New API methods must use `botAuth(...)`, never a hand-built `Authorization` header.

