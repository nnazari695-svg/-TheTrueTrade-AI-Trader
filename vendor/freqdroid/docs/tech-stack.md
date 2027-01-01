# Tech Stack

## Libraries and Frameworks

- **Kotlin Multiplatform** (Kotlin 2.5.0) targeting Android, iOS (iosArm64, iosSimulatorArm64), and Web (wasmJs; the web build is currently broken, see [building.md](building.md#web-kotlinwasm))
- **Compose Multiplatform** 1.13 for shared UI (material3 1.13.0)
- **Koin** for dependency injection
- **Navigation 3** (`org.jetbrains.androidx.navigation3`) for Android's back stack, and **lifecycle ViewModel** for screen models (iPhone's stacks are SwiftUI)
- **Ktor** for HTTP networking
- **SQLDelight** for local database persistence
- **kotlinx.serialization** for JSON parsing
- **AGP 9.5.3** (Gradle 9.9.3, compileSdk 37.2, targetSdk 36) with `com.android.kotlin.multiplatform.library` for KMP library modules

## Module Overview

| Module | Type | Purpose |
|--------|------|---------|
| `:app` | Android Application | Android entry point (MainActivity, Koin init) |
| `:shared` | KMP + Compose | iOS entry point (MainViewController, Koin init, produces `FreqDroidKit` framework) |
| `:webApp` | KMP + Compose (wasmJs) | Web entry point (ComposeViewport, in-memory local data sources, Koin init) |
| `:domain` | KMP Library | Business logic, domain models, data source interfaces, use cases |
| `:core:local` | KMP Library | SQLDelight local persistence |
| `:core:remote` | KMP Library | Ktor HTTP client and FreqTrade API DTOs |
| `:core:notifications` | KMP Library | Push notifications — ntfy subscriber (Ktor stream + OS notify APIs, all platforms) and FCM client (Android only — `FreqDroidMessagingService`, NaCl sealed-box decryption via lazysodium-android) |
| `:feature:common` | KMP + Compose | Navigation contracts (`AppRoute`, `AppNavigator`, `ScreenChrome`), theme, shared composables |
| `:feature:bot` | KMP + Compose | `RouteContent` (every route's content), Android's `AppNavigation` and `MainShell`, bot management and setup, settings (incl. notification settings) |
| `:feature:dashboard` | KMP + Compose | Bots, Pairs and Stats tabs (all bots or one), chart, logs |
| `:feature:trade` | KMP + Compose | The Bot screen (`BotOverviewContent(botId)`) |
| `:feature:backtest` | KMP + Compose | The Backtest tab: FreqTrade servers in webserver mode |

"KMP Library" modules (`:domain` included) apply `kotlinMultiplatform` + `androidKmpLibrary`; "KMP + Compose" adds `composeMultiplatform` + `composeCompiler`. `:webApp` is the only module without an Android target.

## Dependency Graph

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

:feature:bot        → :feature:common, :feature:dashboard, :feature:trade, :feature:backtest, :domain, :core:notifications
:feature:dashboard  → :feature:common → :domain
:feature:trade      → :feature:common → :domain
:feature:backtest   → :feature:common → :domain
:core:local         → :domain
:core:remote        → :domain
:core:notifications → :domain
```

> `:webApp` skips `:core:local` — it provides its own in-memory data sources. See [building.md](building.md#web-kotlinwasm) for CORS requirements.

Features **never** import from `:core`. All data access goes through domain interfaces injected via Koin. The exception is `:feature:bot → :core:notifications` (the ntfy `HttpClient` qualifier and Android notification channels); see [architecture.md](architecture.md#module-dependency-graph).

See [architecture.md](architecture.md) for navigation flow, key domain models, and database schema details.
