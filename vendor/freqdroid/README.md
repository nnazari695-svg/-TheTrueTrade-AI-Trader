![logo](app/src/main/res/mipmap-xxxhdpi/ic_launcher.webp)

# FreqDroid

A client for [FreqTrade](https://www.freqtrade.io), the open-source cryptocurrency trading bot framework. Monitor and manage all your self-hosted bots from one app: follow trades, analyse performance, control the bots, run backtests, and get a push notification when a trade opens or closes.

It runs on Android phones and tablets, on Windows and Linux ([desktop app](https://freqdroid.com/desktop/)), and in a browser: [freqdroid.com/app](https://freqdroid.com/app/), or [on your own network with Docker](https://freqdroid.com/web/). The iPhone, iPad and Mac apps are coming soon. No bot at hand? "Try the demo bot" on the Add Bot screen runs a simulated one inside the app.

Website: [freqdroid.com](https://freqdroid.com)

## Features

- **Bots, Pairs and Stats:** a bottom bar with your bots and their totals, every bot's pairs in one searchable list, and stats for all bots or one.
- **One screen per bot:** balance, unrealised PnL, what the open trades total at their stoplosses, equity and profit charts, positions, orders, fills, closed trades and pairs, the bot's controls and logs, and a warning when it stalls. It updates live over the bot's websocket (FreqTrade API 2.20+).
- **Trading control:** force entries and exits (market or limit, partial exits), cancel stuck orders, delete or reload trades, start, stop, stop buying or reload the config, and manage the blacklist and pair locks.
- **Analytics:** Sharpe, Sortino and drawdown, streaks, exit efficiency, pair breakdowns, balance and wallet history (FreqTrade 2026.4+), a profit calendar, profit by hour, weekday and time held, long against short, how far trades went against you, the bot against holding its coins, and what the next 100 trades could bring.
- **Backtests:** add a FreqTrade server in webserver mode and it gets a tab of its own, apart from your bots. Download candles, run a strategy, and read the result with the same stats and charts as your bots, with each trade on its pair's candles. Compare up to four runs side by side, or backtest a bot from its own screen and see which of its trades match, and where prices, profit and exits differ. How to set it up: [freqdroid.com/backtest](https://freqdroid.com/backtest/).
- **Charts:** candlesticks that refresh on their own, with your strategy's indicators (kept per bot, with templates), its entry and exit signals, and your buys and sells. Switch to another timeframe or another of the bot's pairs, or to any candles a backtest's server has, and on a wide window see two of them at once, linked by time. Six chart types, Heikin-Ashi among them, on a linear or log scale, drawn with [ChartLib](https://codeskraps.com/projects/chartlib/).
- **Tablets and wide windows:** a side rail, lists beside what they open, a bot workspace with its summary, one or two charts and its trades at once, and every stat in one grid.
- **On your computer:** the desktop app reaches your bots as the phone does (no CORS setting), keeps passwords behind the system's keychain, stays in the tray with today's profit and each bot's state, and updates itself.
- **In your browser:** the same app as a web app, with an address per screen, and a download with a Dockerfile to run it next to your bots.
- **Push notifications:** trade alerts through your own [ntfy](https://ntfy.sh) server, or through FreqDroid's push relay on Android and iPhone, which encrypts each message to your phone before it passes through Google or Apple. The desktop and web apps hear your bots themselves, with nothing to set up.
- **Home-screen widgets:** open and today's profit, a profit chart and open trades, for one bot or all of them, on Android and iPhone.
- **App lock and hidden amounts:** FreqDroid's own PIN, with Face ID or fingerprint as a shortcut, and an eye that hides every amount.
- **Secure credentials:** bot and ntfy passwords encrypted with Android Keystore or the iOS Keychain, never stored in the database, and FreqTrade token (JWT) sign-in instead of the password on every request.
- **Demo bot:** a simulated FreqTrade with made-up prices and trades, where every screen and action works.
- **Themes:** an HSL accent-colour picker, and light, dark or system theme.

More at [freqdroid.com/features](https://freqdroid.com/features/).

## Screenshots

| | | |
|:---:|:---:|:---:|
| ![Bot Comparison](images/bot_comparison.png) | ![Open Trades](images/open_trades.png) | ![Chart](website/static/shots/chart.webp) |

![A bot's workspace with two charts, in a browser](website/static/shots/web-two-charts.webp)

*A bot's workspace with two charts, linked by time, in the web app (the demo bot).*

![A backtest compared with a bot, in a browser](website/static/shots/backtest-bot.webp)

*A backtest and a bot side by side, in the web app (an example strategy and a simulated bot).*

More screenshots at [freqdroid.com/screenshots](https://freqdroid.com/screenshots/).

## Download

[Google Play](https://play.google.com/store/apps/details?id=com.codeskraps.freqdroid) · [Windows and Linux](https://freqdroid.com/desktop/) · [Web app](https://freqdroid.com/app/)

## How it's built

One Kotlin Multiplatform codebase for Android, iOS, the desktop and the web, with Compose Multiplatform screens. On iPhone and iPad the tab bar, navigation and menus are SwiftUI, with Liquid Glass on iOS 26. [Architecture](docs/architecture.md) has the module structure.

## Building

```shell
# Android
./gradlew :app:assembleDebug

# iOS framework
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64

# Web (Kotlin/Wasm)
./gradlew :webApp:wasmJsBrowserDevelopmentRun

# Desktop (macOS, Windows, Linux)
./gradlew :desktopApp:run
```

For iOS, open `iosApp/iosApp.xcodeproj` in Xcode and run. For the web build, see [docs/building.md](docs/building.md#web-kotlinwasm), which also has the CORS note on connecting to bot servers. See [docs/building.md](docs/building.md) for full build instructions.

## Documentation

- [Architecture](docs/architecture.md) — module structure, dependency graph, navigation flow
- [Tech Stack](docs/tech-stack.md) — libraries, module table, and dependency details
- [Building](docs/building.md) — prerequisites, build commands, adding new modules
- [Test Bot](docs/test-bot.md) — local dry-run FreqTrade in Docker to try the app against
- [Conventions](docs/conventions.md) — code patterns, naming, and common pitfalls
- [ntfy Setup](docs/ntfy-setup.md) — self-hosted ntfy push notification configuration
- [Push Relay](docs/push-relay.md) — FCM relay (push.freqdroid.com) deployment and operations
- [Desktop Release](docs/desktop-release.md) — Conveyor packages, signing, the Microsoft Store and freqdroid.com/desktop

## Privacy

No accounts or ads, and your trading data never reaches the developer. The [privacy policy](PRIVACY.md) has the details (also at [freqdroid.com/privacy](https://freqdroid.com/privacy/)).

## License

[MIT](LICENSE)
