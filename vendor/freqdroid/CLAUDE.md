# FreqDroid

FreqTrade UI client for Android, iOS, and Web, built with Kotlin Multiplatform and Compose Multiplatform.

## What this project is

An app that connects to one or more self-hosted FreqTrade bots via their REST API. Users manage multiple bots, monitor trades, and view analytics — from a single codebase that runs on Android, iOS, and the web (Kotlin/Wasm).

## How we work

- **Branches:** work starts from `develop`. Small changes go straight on `develop`; anything
  bigger goes on a local `feature/…` or `fix/…` branch cut from `develop`. Once it's merged into
  `develop`, delete the branch and any worktree it had.
- **origin:** only `main`, `develop` and the `v<versionName>` tags are pushed. Other branches stay
  local. Push only when the user asks.
- **Before merging into `develop`:** the app builds and the unit tests pass.
- **Release notes as you work:** in the same commit as the change, add it under `## [Unreleased]`
  in `CHANGELOG.md`. If users would notice it, also add a line to every
  `release-notes/unreleased/<locale>.txt` (one per folder under `fastlane/metadata/android`, at most 500
  characters, no version number). See `release-notes/README.md`.
- **Releasing:**
  1. On `develop`, bump versionName and versionCode. In the same commit,
     `git mv release-notes/unreleased release-notes/v<versionName>` and rename
     `## [Unreleased]` to `## [<versionName>] - <YYYY-MM-DD>` with a `versionCode <N>` line.
  2. If `main` has commits `develop` doesn't, merge `main` into `develop` first. Then bring `main`
     up to `develop`.
  3. Tag `v<versionName>` on `main` and build and upload from `main` (`fastlane internal`).
- **Privacy:** a change to what the app sends anywhere (analytics events, new endpoints, crash
  data) updates `PRIVACY.md` and `website/content/privacy/_index.md` in the same commit, and lists any Play Data safety or App Store
  privacy label answers the user has to change by hand.
- **Usage stats and crash reports:** features send usage stats through `:domain`'s `UsageStats`
  (Umami behind it): page names are stable paths without ids (`AppRoute.page` in `:feature:common`,
  one line per new route), event data never carries a bot's name, URL or login, ntfy settings,
  webhook URLs, push tokens or trade data, and everything respects Settings → Privacy → Usage
  stats. Crash reports (GlitchTip) run every message through `CrashScrubber` (`:domain`, with
  tests); add a pattern there when a report shows something new. See
  [docs/crash-reporting.md](docs/crash-reporting.md).

## Release specifics

Read by the `release` skill (`~/.claude/skills/release/SKILL.md`), which runs the whole Play release.

- **Version:** `versionCode` and `versionName` in `buildSrc/src/main/kotlin/com/codeskraps/freqdroid/ConfigData.kt`.
  Then run `./gradlew :app:syncVersionToIos` and commit `iosApp/Configuration/Config.xcconfig` with
  the bump; it doesn't update on its own.
- **Tests:** `./gradlew :app:assembleDebug allTests` (Android host, iOS simulator and Wasm). A Wasm
  compile that fails with "Declaration redefinition" after declarations moved between files is stale
  incremental state: rerun that task with `--rerun`.
- **Release build to smoke-test:** `./gradlew :app:installRelease` (R8 minified). With a bot
  connected, check the bot list, open trades, trade history, a chart, notifications and Settings.
  For the bot, `testBot/run.sh up` starts a local dry-run FreqTrade in Docker with open and closed
  trades; `testBot/run.sh creds` prints what to enter (see [docs/test-bot.md](docs/test-bot.md)).
  Also check the demo bot (Add Bot → Try the demo bot): App Review signs in with it.
- **Pre-launch report:** Play generates none for internal-track uploads (FreqDroid has never had
  one), so the smoke test above is the device check. For a report, upload to closed testing
  (alpha) first; its crawler only reaches Add Bot without a bot.
- **ChartLib:** a chart change may need a ChartLib release first (`~/AndroidStudioProjects/ChartLib`,
  `./publish.sh` → Gogs MavenRepo). Update its README install snippets and `CHANGELOG.md`, and
  check MavenRepo's `maven-metadata.xml` still lists every version after publishing.
- **Files in the repo root:** `keystore.properties`, `local.properties` and `secrets.properties`
  (GlitchTip DSN; without it a release build sends no crash reports and warns).
- **Play listing:** `fastlane/metadata/android/en-GB/` only.
- **App Store:** app id 6834137929 (`https://apps.apple.com/app/id6834137929`), iPhone and iPad (iPad from
  the version after 4.4.0), not released yet (first version in review). `fastlane ios status|metadata|beta|submit` from `fastlane/AppStoreFastfile`
  (copy of `~/Repos/mysystem/appstore/Fastfile`, imported by the Play `Fastfile`), store text in
  `fastlane/metadata/ios/en-GB/`, screenshots in `fastlane/screenshots/ios/en-GB/` (iPhone 6.9" `iphone69-*` and iPad 13" `ipad13-*`). What to fill
  in by hand (App Privacy, age rating, availability without China mainland, review notes with the demo bot):
  [docs/app-store.md](docs/app-store.md). `fastlane ios beta` uploads the archive's dSYMs to GlitchTip
  (`scripts/upload-dsyms.sh`, [docs/crash-reporting.md](docs/crash-reporting.md)). The iOS app builds with
  `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Release -destination 'generic/platform=iOS Simulator' build`.
- **codeskraps.com:** project page `~/Repos/blog/content/projects/freqdroid/`, images
  `~/Repos/blog/static/images/freqdroid/`. The privacy policy isn't there.
- **README is the project page:** a push to `main` publishes `README.md` and `CHANGELOG.md` at
  codeskraps.com/projects/freqdroid/ (gitshelf), so describe the app there, once. The blog holds only the page's
  front matter (store links, status, stack, screenshots) and images.
- **App website:** `website/` is freqdroid.com. It deploys through a Gogs hook when `main` is pushed
  (`~/Repos/mysystem/me/freqdroid-deploy/`). Privacy is in `website/content/privacy/_index.md`,
  next to `PRIVACY.md`. A release that changes a feature updates its home page copy
  (`website/content/_index.md`); What's new builds itself from `release-notes/`. Layout,
  screenshots and rules: [website/README.md](website/README.md).
- **Desktop app:** after the tag, from `main`, `scripts/deploy-desktop.sh` builds the jar and
  `conveyor make site` (about 6 minutes) and puts the packages and update metadata on
  freqdroid.com/desktop. Smoke-test the Mac build first (`./gradlew :desktopApp:run` or the zip);
  Windows and Linux aren't tried by hand. Setup, signing, notarization and the Windows certificate:
  [docs/desktop-release.md](docs/desktop-release.md).
- **Microsoft Store:** live since 2026-12-28 (Store ID 9N7RHW7X8W64), so every release updates it. After the tag,
  from `main` and after `deploy-desktop.sh` (which empties `output/`), `conveyor make windows-msix` writes
  `output/freqdroid-<versionName>.x64.msix`; then Partner Center → FreqDroid → Start update: replace the package, compare
  the listing with `fastlane/metadata/windows/en-GB/`, submit. Certification takes up to a few days. Steps and
  what trips it: [docs/desktop-release.md](docs/desktop-release.md#submitting-a-store-update).
- **Web app:** after the tag, from `main`, `scripts/deploy-web.sh` builds `./gradlew :webApp:webZip`,
  puts the app on freqdroid.com/app and the zip (app + Dockerfile) on freqdroid.com/download, and
  checks both. A change to the nginx site is made in `website/nginx/freqdroid.com.conf` first
  ([docs/web-release.md](docs/web-release.md)).
- **Screenshots:** Play's are in `fastlane/metadata/android/en-GB/images/`: `phoneScreenshots`, and
  `tenInchScreenshots` (2560×1600, landscape, `Pixel_Tablet` AVD) with `sevenInchScreenshots` resized
  from them to 1920×1200. A change to a wide layout (rail, two panes, bot workspace) retakes the tablet
  sets and the iPad ones; how is in [docs/app-store.md](docs/app-store.md#retaking-the-screenshots).

## Architecture

Multi-module clean architecture. `:domain` is the bridge between `:core` and `:feature` modules — features don't depend on core directly, with no exceptions. Settings are `:domain`'s `SettingsRepository` (bound in `:core:notifications`); the UI's typed preferences are `UiPrefs` in `:feature:common`.

```
:app / :shared / :webApp   Platform entry points (Android / iOS / Web)
:desktopApp                Desktop entry point (macOS, Windows, Linux on the JVM; in progress, docs/plan-desktop.md)
:domain                    Models, interfaces, use cases — no platform code
:core:local                SQLDelight persistence (Android/iOS only)
:core:remote               Ktor HTTP client + FreqTrade API DTOs
:core:notifications        ntfy subscriber + FCM messaging service (Android FCM client lives here)
:core:analytics            Crash reports (GlitchTip) and usage stats (Umami); Android and iOS, entry points only
:feature:common            Navigation contracts (AppRoute, AppNavigator, ScreenChrome), theme, shared composables
:feature:bot               RouteContent (every route's content), Android's AppNavigation and MainShell, bot management, settings
:feature:dashboard         Bots, Pairs and Stats tabs (all bots or one), chart, logs
:feature:trade             The Bot screen (BotOverviewContent(botId))
:feature:backtest          The Backtest tab, for FreqTrade servers in webserver mode (docs/plan-backtest.md)
pushRelay/                 FastAPI service (Python) — bridges FreqTrade webhooks to FCM / APNs at push.freqdroid.com
```

`:webApp` doesn't use `:core:local` (SQLDelight's WebWorkerDriver requires async mode): bots and settings are in localStorage, passwords encrypted with a non-extractable WebCrypto key (`WebSecretStore`), the rest in memory. Notifications are stubbed on web. The push relay serves Android through FCM and iPhone through APNs directly (no Firebase on iOS); the iPhone's Notification Service Extension (`iosApp/NotificationService/`) decrypts, and registration is common code (`FcmRegistrar`).

See [docs/architecture.md](docs/architecture.md) for the full dependency graph, [docs/push-relay.md](docs/push-relay.md) for relay ops.

## How to build

```shell
./gradlew :app:assembleDebug                                    # Android APK
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64           # iOS framework
./gradlew :webApp:wasmJsBrowserDevelopmentRun                   # Web dev server (localhost:8080, or the next free port)
./gradlew :desktopApp:run                                       # Desktop app (debug: logs on, no stats or crash reports)
```

iOS: open `iosApp/iosApp.xcodeproj` in Xcode and run. Web ships too: hosted at freqdroid.com/app and as a download with a Dockerfile ([docs/web-release.md](docs/web-release.md)); no `Dispatchers.IO` in commonMain, which Wasm lacks. The browser enforces CORS — the bot server must send `Access-Control-Allow-Origin` headers (see [docs/building.md](docs/building.md#web-kotlinwasm)). See [docs/building.md](docs/building.md) for full setup.

## Key conventions

- New modules apply a buildSrc convention plugin: `id("freqdroid.kmp-compose")` for a feature, `id("freqdroid.kmp-library")` for core (see [docs/building.md](docs/building.md#convention-plugins))
- No `String.format()` in common code — JVM-only; use multiplatform alternatives
- All gradle dependencies declared in `gradle/libs.versions.toml`
- Domain interfaces implemented in `:core`, wired via Koin modules
- A screen is an `AppRoute` plus a `@Composable XContent(args)` (bar via `ProvideChrome`, navigation via `LocalAppNavigator`); business logic in a `ViewModel` (`XViewModel`) from `rememberViewModel`. iPhone's bars and stacks are SwiftUI (`iosApp/iosApp/ContentView.swift`)
- Closed trade queries order by `close_date DESC` (trade IDs are per-bot, not global)

See [docs/conventions.md](docs/conventions.md) for patterns, pitfalls, and database notes.

## Git

- Do not add `Co-Authored-By` lines to commit messages
