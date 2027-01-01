# Trade Mohammad — Freqtrade + FreqDroid integration

## Product direction
Keep the existing TheTrueTrade project and its `main` branch untouched. This branch is the integration workspace.

Reuse the existing FreqDroid mobile UI as the presentation layer; do not redesign its dashboard. Add only product identity/settings where necessary. Use Freqtrade as the execution/backtesting framework, with all initial trading restricted to dry-run/demo.

## Important upstream facts
- FreqDroid is a remote mobile client. It does not run a trading engine on the phone.
- FreqDroid's upstream source is published at https://codeskraps.com/projects/freqdroid/ (source archive: https://codeskraps.com/projects/freqdroid/freqdroid.tar.gz) and its public listing identifies the project as MIT licensed.
- Freqtrade is a Python trading engine with a REST API, dry-run, backtesting, and FreqAI machine-learning facilities.
- Freqtrade's documented exchange list does not list Nobitex as a supported exchange. Nobitex therefore requires a separately implemented and tested adapter; do not assume CCXT compatibility without verification.

## Integration architecture
1. Android client: upstream FreqDroid UI and its existing API client.
2. Engine service: Freqtrade, initially configured for dry-run only.
3. Exchange/data adapter: Nobitex public market-data adapter first; private trading endpoints are out of scope until public data and dry-run simulation are validated.
4. Strategy layer: deterministic baseline strategy + FreqAI experiment, kept separately so model predictions cannot silently override risk controls.
5. Risk layer: hard limits for stake size, max open positions, stop loss, daily loss, and stale/missing market data.
6. Persistence/telemetry: store candles, model versions, predictions, decisions, simulated orders, fees, and outcomes for reproducible evaluation.

## AI development rules
- Never call a model output a probability unless calibrated and validated out-of-sample.
- No training on future data; use chronological train/validation/test splits and walk-forward evaluation.
- Compare AI strategy against simple baselines after fees and slippage.
- Keep a complete decision explanation: market regime, timeframe agreement, indicators/features, entry trigger, invalidation, stop, target, and risk.
- Do not enable live trading in this project milestone.

## Milestones
- M0: verify upstream source access, license, build instructions, and Freqtrade/FreqDroid API compatibility.
- M1: build upstream FreqDroid unchanged and connect it to a local/test Freqtrade instance.
- M2: implement Nobitex public candles/ticker/order-book ingestion and data-integrity tests.
- M3: implement demo strategy, position sizing, and risk controls.
- M4: add FreqAI experiment, walk-forward tests, and model-performance reports.
- M5: integrate product branding/settings and produce a test APK.

## Current status
- Verified that the official source browser exposes raw source files and a 19.9 MB source archive; the upstream license file identifies MIT licensing.
- Added `.github/workflows/build-freqdroid-upstream.yml`. It downloads the official archive at CI time, uses JDK 21 and the upstream Gradle wrapper, builds `:app:assembleDebug`, verifies the APK, and uploads it as a separate artifact.
- This is a reproducible upstream build-verification path, not yet a source import or a merged Trade Mohammad app. The existing app and workflow remain unchanged.
- Next: run the upstream workflow; if it succeeds, use its build result as the baseline for branding and integration work. Freqtrade engine, Nobitex market-data adapter, AI strategy, and risk layer remain separate milestones.


## Verified integration findings (2027-01-02)
- The source-import workflow completed successfully: official FreqDroid source is now vendored under `vendor/freqdroid/`, and its standalone debug APK was built and uploaded.
- The upstream app is not a small UI library. It is a Kotlin Multiplatform application with its own `:app`, `:domain`, `:shared`, `:feature:*`, and `:core:*` modules, its own Application class, dependency-injection graph, manifest services/receivers, and launcher Activity.
- The upstream build currently targets AGP 9.5.3, Kotlin 2.5.0, Compose Multiplatform 1.13.0, and Gradle 9.9.4. The existing Trade Mohammad app currently targets AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, and Java 17. A direct module include without a coordinated build-system migration is not safe and is likely to fail or create plugin/resource conflicts.
- FreqDroid's launcher Activity and Application class cannot simply be copied into the existing app: the Android manifest has a single application class and launcher entry, and both products currently define their own app-level startup/DI lifecycle.
- FreqDroid is a client for a running Freqtrade REST API (2.20+), not the engine. Its demo bot is simulated. A real integration still needs an independently hosted Freqtrade service and a tested exchange/data bridge. The current Nobitex adapter is read-only and is not an order-execution connector.

## Next engineering sequence
1. Keep the current Trade Mohammad app build intact while preparing a dedicated integration branch build based on the upstream Gradle toolchain.
2. Convert the upstream Android app module into an embeddable Android library and resolve manifest/Application/Activity ownership; retain its feature/core modules.
3. Add Trade Mohammad as the single launcher/product shell and connect navigation to the embedded FreqDroid screens.
4. Run a combined Android build and unit tests; fix dependency, resource, manifest, and package conflicts before producing any APK.
5. Only after the combined APK passes, connect the FreqDroid client to a test Freqtrade API. Keep all trading dry-run/demo.

Do not label the source import or the separate upstream APK as a merged app. The combined APK does not yet exist.


## Integration spike — deeper build and manifest audit (2027-01-02)

The isolated branch `freqdroid-embed-experiment` is based on the integration branch; no changes are being made to `main`.

Additional verified blockers before a combined build:

- FreqDroid's Android app module applies `com.android.application` and the Google Services plugin. It sets its own `applicationId`, app version, debug suffix, Compose BuildConfig, signing configuration, and Firebase configuration. It cannot be consumed as a library unchanged.
- Its manifest declares `com.codeskraps.freqdroid.di.FreqDroidApp` as the Application class and its own exported launcher Activity. It also contributes notification services, receivers, widget components, and permissions. The host app must own the sole launcher and Application lifecycle; FreqDroid's startup must be refactored into an explicit initializer before this can be safely embedded.
- The FreqDroid Application initializer starts a global Koin container and eagerly creates sync, notification, widget, lock, and analytics services. Simply calling it from Trade Mohammad would cause lifecycle and dependency ownership conflicts; it needs a controlled startup boundary and configuration for optional services.
- FreqDroid app depends on its full set of domain, feature, and core modules, not just one screen. The feature modules are Kotlin Multiplatform modules using the newer Android KMP library plugin. The root project would need the upstream version catalog and convention-plugin build logic, compatible plugin management, and upstream Maven repository configuration.
- The upstream catalog currently specifies AGP 9.5.3, Kotlin 2.5.0, Compose Multiplatform 1.13.0, Android compile SDK 37.2, and Gradle 9.9.4. The FreqDroid root settings also use a custom Maven repository at `git.codeskraps.com`; the current host settings do not include it and enforce `FAIL_ON_PROJECT_REPOS`.
- The upstream app applies Google Services and references Firebase Messaging. The combined build must either configure a valid Firebase project for the merged package or isolate/remove the optional FCM integration; copying its manifest metadata alone is insufficient.
- The FreqDroid application package and Trade Mohammad package differ. The host must preserve one application ID and handle any hard-coded app resources, BuildConfig values, deep links, widget intents, and PendingIntent identities deliberately.

### Safe decision from this spike

Do not perform a blind Gradle upgrade or change the upstream app plugin in place. That would risk breaking the known-good standalone APK and still would not resolve the two Application/DI lifecycles. The correct next implementation unit is an extraction/refactor of FreqDroid's startup and Android app shell, with the upstream source retained intact as a reference. After that, wire only the required feature modules into the host and compile incrementally.

### Current deliverables and limits

- The previously built Trade Mohammad APK remains a standalone demo-market app and does not contain FreqDroid.
- The separately built upstream FreqDroid APK remains a standalone FreqDroid client and does not contain Trade Mohammad.
- No combined APK is available until the app-shell and startup refactor passes CI.


## Integration design decision — preserve FreqDroid as a second in-app Activity (2027-01-02)

A safer first combined-app shape is now identified: retain Trade Mohammad as the only launcher and keep FreqDroid's existing Compose navigation in a separate, non-exported Activity inside the same APK. This avoids trying to transplant its navigation graph into the existing large TradeMohammadApp composable.

Proposed flow:
- Android launcher opens Trade Mohammad's existing MainActivity.
- A clearly labeled in-app destination opens a new internal FreqDroid Activity (based on its existing FragmentActivity, needed by BiometricPrompt).
- Both Activities share the same process, app storage sandbox, and one application lifecycle.
- FreqDroid's app module becomes an Android library; its manifest launcher intent-filter is removed, while only the internal Activity and required services/receivers remain.
- FreqDroidApp's onCreate work is extracted into an explicit FreqDroidInitializer. The host Application calls it once. The library must not declare or instantiate a second Application.
- FreqDroid's Koin graph remains namespaced/owned by one startup path. Initialization must be idempotent to avoid duplicate global Koin starts.
- Keep the first integration milestone limited to the dashboard/bot/trade/backtest modules and the remote/local/domain dependencies they require. Optional push-relay/FCM, analytics, widgets and desktop/web targets must be either deliberately included with their configuration or excluded from the first Android milestone; no accidental manifest merge.
- Preserve Trade Mohammad's applicationId and signing identity. FreqDroid's app label/icon/launcher resources must not replace the host product identity.

### Build gates before APK handoff
1. Upstream standalone FreqDroid build passes unchanged.
2. Existing Trade Mohammad unit tests and debug APK build pass unchanged.
3. Converted FreqDroid library compiles with all required feature modules.
4. Manifest merger has exactly one launcher Activity and one Application class; internal FreqDroid Activity is not exported.
5. App launches into Trade Mohammad; navigation opens FreqDroid and back returns correctly.
6. FreqDroid API settings accept a test Freqtrade REST endpoint; no real exchange keys/orders are enabled.
7. Combined APK installs and launches on Android API 26+; smoke tests cover process restart and notification permission behavior.

The combined app has not yet passed these gates. The design above is the chosen extraction path, not a claim that the conversion is already implemented.


## Embedded Android integration implementation (2027-01-02)

An isolated first-pass integration has now been committed on `freqdroid-embed-experiment`:

- Root settings include FreqDroid's Android-required modules and its convention-plugin build as an included build; web, desktop and iOS-only app shells are not included.
- The upstream version catalog and its `ConfigData` / `CrashReportingIds` Gradle build constants are made available to the combined root.
- The FreqDroid `:app` module is converted to an Android library, retaining its dashboard, bot, trade, backtest, local storage, remote API, notifications and analytics dependencies.
- FreqDroid's launcher intent-filter and Application declaration were removed from the library manifest. Its main screen is now an internal Activity; its background components and widget declarations remain library contributions.
- The host application declares `FreqDroidApp` as the single Application class, and the Trade Mohammad header now contains an in-app FreqDroid entry point.
- The host app remains the sole launcher and retains its package/application ID.

Important qualification: this is an integration build candidate, not yet a verified combined APK. CI must confirm Gradle configuration, KMP module compilation, manifest merging, and APK assembly. The upstream Firebase configuration is registered for the upstream package name; push-relay FCM registration must be treated as unavailable until a valid Firebase client is configured for the host package. No real exchange execution is enabled.
