# Crash reports and usage stats

Release builds report crashes to GlitchTip and count screens in Umami, both self-hosted on `me`,
on Android and iOS, the way Public Pool does. The web app has neither.

| | Crash reports | Usage stats |
|---|---|---|
| Server | GlitchTip, `crash.codeskraps.com`, org `hyprr`, project **FreqDroidApp** (slug `freqdroidapp`, id 11) | Umami, `umami.codeskraps.com`, website **FreqDroid app** (`00dabb6f-6061-47e8-a971-3eb3f6ca67c2`, domain `com.codeskraps.freqdroid`) |
| Android | Sentry's Android SDK (`sentry-android-core`), `CrashReporting` in `core/analytics/src/androidMain` | UmamiLib, `analyticsModule` in `:core:analytics` |
| iOS | sentry-cocoa (Swift package of `iosApp`, up to next major from 9.34.0; 9 made `SentryException.value` optional), `iosApp/iosApp/CrashReporting.swift` | the same UmamiLib client, from Kotlin |
| Off in | debug builds, or a blank DSN | debug builds (blank website id), or Settings → Privacy → Usage stats off |

Both are separate from the push relay's own GlitchTip project (`freqdroid-push-relay`, id 6,
[push-relay.md](push-relay.md)) and from the freqdroid.com website's Umami website ("FreqDroid").

## Modules

- `:domain`: `UsageStats` (the interface features use, with a `NoOp`), the Usage stats switch's
  use cases (`Get`/`Apply`/`SetShareUsageStatsUseCase`, settings key `share_usage_stats`, on until
  turned off) and `CrashScrubber`.
- `:core:analytics` (Android and iOS; UmamiLib has no Wasm target): `UmamiUsageStats`,
  `analyticsModule(debug)`, the generated `CrashSettings.DSN`, Android's `CrashReporting`. Only the
  entry points depend on it: `:app`, and `:shared`'s iosMain, which also has `CrashReportingBridge`
  (DSN and scrubber for Swift). `:webApp` binds `UsageStats.NoOp`.
- iOS crash reporting is Swift rather than Sentry KMP (as Weekly Weather and Tuckwall use): no
  Kotlin module links Sentry on iOS, so every module's tests still run on the iOS simulator.

## How it starts

- **Android:** `CrashReporting.init` runs first in `FreqDroidApp.onCreate`, before Koin, so crashes
  while starting up are caught too (`enabled = !BuildConfig.DEBUG`, release = `versionName`). The
  SDK's own start-up from the manifest is off (`io.sentry.auto-init`). After `startKoin`,
  `ApplyShareUsageStatsUseCase` hands the saved switch to Umami.
- **iOS:** `CrashReporting.start()` runs first in `iOSApp.init`, before `initKoin()`; it's compiled
  out of Debug builds (`#if DEBUG`), and the release is `CFBundleShortVersionString`. `initKoin()`
  applies the switch after Koin starts; debug comes from `Platform.isDebugBinary`.
- **Umami** waits for that first `setEnabled` before sending anything (`waitForConsent`), so an
  opted-out user's first screen never slips out.

## The DSN

`CrashSettings.DSN`, which `core/analytics/build.gradle.kts` (`generateCrashSettings`) generates into
`commonMain` from the `GLITCHTIP_DSN` environment variable, else `glitchtipDSN` in the root
`secrets.properties` (git-ignored; copy `secrets.properties.example`). buildSrc `CrashReportingIds`
reads it for both that module and `:app`. It isn't a real secret (it ships in the app) but stays
out of git. Without it a release build still succeeds, sends no crash reports, and `:app`'s
`checkCrashReporting` prints a warning. **Put `secrets.properties` in every checkout you build a
release from** (the main checkout and any worktree).

## What is sent

**Usage stats:** a page view each time a route's screen starts (shown, returned to, or the app
brought back on it: `TrackRoutePage` in `RouteScreen`, on both platforms), named by `AppRoute.page`
in `:feature:common`: stable paths without ids or arguments (`home`, `bot/overview`, `chart`,
`settings/notifications`). The Stats chips count themselves with `TrackPage` (`stats/profit`), and the wide grid as `stats/dashboard`. A
new route needs a page there (`RoutePagesTest`). One event: `bot_added` with `demo` true or false. UmamiLib adds the app version
(identify), OS, device type, screen size and language; no install id (`linkSessions` off).
`UmamiPayloadTest` (`core/analytics/src/iosTest`, iOS simulator) shows the real request body.

**Crash reports:** `configure` turns off breadcrumbs, sessions, screenshots, view hierarchy and
tracing; `scrub` drops the user, install id, device id and name, language, time zone and boot
time, and runs every message and exception value through `CrashScrubber`. iOS does the same and
also turns off failed-request events (they carry the bot's URL), and drops the device and culture
context keys. `CrashScrubber` (`domain/.../crash/`, `CrashScrubberTest` on the JVM and the iOS
simulator) removes:

- response bodies (Ktor's `Text: "…"`) and the JSON a parse failed on (`JSON input: …`), and any
  JSON value;
- data-class dumps (`Bot(…)`, `Trade(…)`) and loose fields (`user=`, `password=`, `topic=`,
  `token=`, `pair=`, …);
- credentials: auth headers, Bearer / Basic, JWTs, logins in URLs, 32+ character tokens (push
  tokens, keys);
- bot URLs down to the scheme and FreqTrade's `/api/v1/<endpoint>` (no host, port, proxy path,
  query or what follows the endpoint), host names other than the app's own servers, IP addresses
  and e-mail addresses;
- ntfy topics (`freqdroid-<bot>`) and pair names (`BTC/USDT`, `ETH/USDT:USDT`).

`CrashReportingTest` (`core/analytics/src/androidHostTest`) sends a crash with the release options
to a local HTTP server standing in for GlitchTip and checks the envelope. Never add breadcrumbs,
tags or extras holding a bot, a login, a topic or trade data; keep `PRIVACY.md` and the store
answers below in sync with what is sent.

## Store answers

Change these together with `PRIVACY.md`, `website/content/privacy/_index.md` and
`iosApp/iosApp/PrivacyInfo.xcprivacy`.

- **Play Data safety**, on top of what was declared before (the push relay's data is unchanged):
  - App activity → **App interactions**: collected, not shared, optional (the switch), Analytics.
  - Location → **Approximate location**: collected, not shared, optional (the switch), Analytics.
    Umami estimates a country, region and city from the IP address.
  - App info and performance → **Crash logs** and **Diagnostics**: collected, not shared,
    required (no switch), Analytics. Crash reports carry the device's state (memory, battery).
  - Not processed ephemerally; encrypted in transit; no new Device or other IDs.
- **App Store App Privacy:** see [app-store.md](app-store.md) (Coarse Location, Product
  Interaction, Crash Data; not linked, no tracking).

## R8 mappings

After every `bundleRelease` or `assembleRelease` (fastlane included), `:app:uploadReleaseMapping`
runs `scripts/upload-mapping.sh` (the same script as Public Pool, Weekly Weather and Hyprr): it
archives the mapping as `app/release/FreqDroid-v<version>.<code>-mapping-<map id>.txt.gz`
(git-ignored) and uploads it to GlitchTip. It never fails the build: without a token, or if
GlitchTip is down, it only warns. It is skipped when there is no DSN. `app/proguard-rules.pro`
keeps the names of the app's own Throwables, since GlitchTip groups issues by exception type.

Token: `GLITCHTIP_AUTH_TOKEN`, else `glitchtip.authToken` in `local.properties`, else
`~/.sentryclirc` (GlitchTip → Profile → Auth Tokens, `project:write`). To upload a mapping again:
`GLITCHTIP_ORG=hyprr GLITCHTIP_PROJECT=freqdroidapp scripts/upload-mapping.sh app/release/<archive>.txt.gz`.

GlitchTip 7.0 skips mappings over its symbolication budget (about 78 MB on `me`): check the first
FreqDroid event shows retraced frames; otherwise retrace locally with the archived mapping whose
map id matches the frames' `r8-map-id-…`.

## iOS dSYMs

`scripts/upload-dsyms.sh [--optional] <.xcarchive | dSYM folder | .dSYM>` uploads an iOS build's
dSYMs to the same project (from Public Pool), with the same token lookup. `fastlane ios beta` runs it
on the archive it builds. Check with the first TestFlight crash that GlitchTip symbolicates the
frames.

## Testing it

- Unit tests: `CrashScrubberTest`, `ShareUsageStatsTest` (`:domain`), `CrashReportingTest`
  (`:core:analytics`, JVM), `UmamiPayloadTest` (`:core:analytics`, iOS simulator),
  `ScreenViewsTest` (`:feature:bot`). All in `./gradlew allTests`.
- Android: install a release build with a DSN, run `adb shell am crash com.codeskraps.freqdroid`,
  and look for the event in GlitchTip; open a few screens and look for them in Umami's
  **FreqDroid app** website (Realtime).
- iOS: a Release build with a DSN (`xcodebuild … -configuration Release`, or TestFlight) reports;
  Debug builds never do. sentry-cocoa sends a crash on the next launch after it.
