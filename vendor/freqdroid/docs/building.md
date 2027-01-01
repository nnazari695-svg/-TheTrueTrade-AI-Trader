# Building FreqDroid

## Prerequisites

- An Android Studio release that supports AGP 9.5.1 (for Android)
- Xcode 16+ (for iOS)
- JDK 21+
- Kotlin 2.5.0 and Gradle 9.9.3 (managed via `libs.versions.toml` and the Gradle wrapper)

## Android

```shell
# Debug APK
./gradlew :app:assembleDebug

# Install on connected device
./gradlew :app:installDebug
```

The APK is output to `app/build/outputs/apk/debug/`.

To try it against a bot without using a live one, `testBot/run.sh up` starts a dry-run FreqTrade in Docker; see [test-bot.md](test-bot.md).

The Firebase client config `app/google-services.json` is committed (it contains only public client identifiers, not secrets — both `com.codeskraps.freqdroid` and `com.codeskraps.freqdroid.debug` package names are registered). The `google-services` Gradle plugin processes it at build time. The matching server-side credential (Firebase Admin service-account JSON) is **not** in the repo and lives only on the push relay — see [push-relay.md](push-relay.md).

## iOS

```shell
# Build the shared Kotlin framework for simulator
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64

# Build for device
./gradlew :shared:linkDebugFrameworkIosArm64
```

Then open `iosApp/iosApp.xcodeproj` in Xcode and run on a simulator or device. The Xcode build phase runs `:shared:embedAndSignAppleFrameworkForXcode` automatically.

## Web (Kotlin/Wasm)

> `:core:remote`'s data sources run on `Dispatchers.Default` (Kotlin/Wasm has no `Dispatchers.IO`; Ktor doesn't block, so the work there is JSON decoding). Blocking SQLite work in `:core:local` uses its `ioDispatcher` expect/actual. The dev server asks for port 8080 and takes the next free one when that is busy (the test bot's Docker container holds 8080).

```shell
# Development server with hot reload (http://localhost:8080, or the next free port)
./gradlew :webApp:wasmJsBrowserDevelopmentRun

# Production build
./gradlew :webApp:wasmJsBrowserDistribution
```

The production output goes to `webApp/build/dist/wasmJs/productionExecutable/`.

The web build doesn't use SQLDelight. Bots and settings are kept in the browser's localStorage for the site, with passwords encrypted by a key the browser won't export (WebCrypto, kept in IndexedDB); trades and stats are in memory and fetched again after a reload. Clearing the site's data in the browser forgets everything. Notifications are stubbed out (no-ops).

### CORS

Browsers enforce [Cross-Origin Resource Sharing (CORS)](https://developer.mozilla.org/en-US/docs/Web/HTTP/CORS): the web app can only reach a bot that allows the page's origin. Android and iOS are not affected. Ways to allow it:

1. **FreqTrade's `CORS_origins`**: add the page's origin to `api_server` in the bot's config, e.g. `"CORS_origins": ["http://localhost:8080"]` for the dev server or `["https://freqdroid.com"]` for the hosted copy, and restart the bot.
2. **The Docker image's bot proxy**: `BOTS="name=http://bot:8080"` serves the bot under the page's own origin at `/bots/name`, so no CORS is needed ([web-release.md](web-release.md#docker-image-and-the-bot-proxy)).
3. **Reverse proxy headers**: if the bot is behind nginx or Caddy, add `Access-Control-Allow-Origin` (and `-Headers: Content-Type, Authorization`, `-Methods: GET, POST, DELETE, OPTIONS`) there.

A page opened over https:// also can't reach an `http://` bot at all (mixed content), whatever the bot allows; Add Bot warns about it on the web.

### Release

`./gradlew :webApp:webZip` builds the release zip (the app plus its Docker image files), and `scripts/deploy-web.sh` puts the app on freqdroid.com/app and the zip on freqdroid.com/download. See [web-release.md](web-release.md).

## Adding a New Feature Module

1. Create `feature/<name>/build.gradle.kts` with `plugins { id("freqdroid.kmp-compose") }` and its own dependencies (see `feature/trade/build.gradle.kts`). The plugin sets the targets, the namespace (from the module path), host tests and the Compose and Koin libraries.
2. Add `include(":feature:<name>")` to `settings.gradle.kts`.
3. Add a Koin module file at `feature/<name>/src/commonMain/.../di/<Name>Module.kt`.
4. Register the Koin module in `app/.../FreqDroidApp.kt`, `shared/.../MainViewController.kt` and `webApp/.../Main.kt`.
5. Run `./gradlew :app:assembleDebug` to verify Gradle sync.

## Adding a New Core Module

1. Create `core/<name>/build.gradle.kts` with `plugins { id("freqdroid.kmp-library") }` (`freqdroid.kmp-base` for Android and iOS only, no web) and its own dependencies; see `core/remote/build.gradle.kts`.
2. Add `include(":core:<name>")` to `settings.gradle.kts`.
3. Add the module as a dependency in `app/build.gradle.kts`, `shared/build.gradle.kts` and (unless it is native-only, like `:core:local`) `webApp/build.gradle.kts`.
4. If the module exposes a domain interface with platform-specific implementations, register each impl in `platformModule()` in `FreqDroidApp.kt`, `MainViewController.kt` and `Main.kt`.
5. **Note:** if your implementation class takes a type from another `:core` module as a constructor parameter (e.g. Ktor's `HttpClient` from `:core:remote`), add that library as a direct dependency in `app/build.gradle.kts` as well — Kotlin needs the type visible at compile time even though Koin resolves it at runtime.

## Build Config

Centralized in `buildSrc/src/main/kotlin/com/codeskraps/freqdroid/ConfigData.kt`:
- `compileSdk` and `compileSdkMinor` (37.2: Compose Multiplatform 1.13 needs 37.1 or later), `minSdk`, `targetSdk`, `jvmTargetVersion` (17). The library modules get these from the convention plugins (below), `:app` and `:shared` set them themselves.
- App `versionCode` and `versionName`
- `isMinifyRelease`, `isMinifyDebug`

### Convention plugins

The library modules apply one of three precompiled plugins in `buildSrc/src/main/kotlin/`:

| Plugin | What it sets up | Used by |
|---|---|---|
| `freqdroid.kmp-base` | Kotlin Multiplatform + Android KMP library (namespace from the module path, `compileSdk`, `minSdk`, JVM target, host tests), iOS targets, `kotlin-test` and `coroutines-test` in `commonTest` | `:core:analytics` (no web target) |
| `freqdroid.kmp-library` | `kmp-base` plus `wasmJs { browser() }` | `:domain`, `:core:local`, `:core:remote`, `:core:notifications` |
| `freqdroid.kmp-compose` | `kmp-library` plus Compose Multiplatform, its compiler, the Compose libraries, `lifecycle-runtime-compose`, `koin-core` and `koin-compose` | `:feature:*` |

The Kotlin, Android and Compose Gradle plugins are buildSrc dependencies (`gradlePlugin-*` in `libs.versions.toml`), so every module applies them by id without a version: `id("org.jetbrains.kotlin.multiplatform")`, not `alias(libs.plugins.kotlinMultiplatform)`, which fails with "already on the classpath with an unknown version".

To bump the version, update `versionCode` and `versionName` in `ConfigData.kt`, then run:
```shell
./gradlew :app:syncVersionToIos
```
This updates `iosApp/Configuration/Config.xcconfig` to match. The version in Settings → About is also generated from `ConfigData` at build time.

In the same commit, rename `release-notes/unreleased/` to `release-notes/v<versionName>/` and date the `## [Unreleased]` section of `CHANGELOG.md` (see [release-notes/README.md](../release-notes/README.md)).

All library versions are in `gradle/libs.versions.toml`.
