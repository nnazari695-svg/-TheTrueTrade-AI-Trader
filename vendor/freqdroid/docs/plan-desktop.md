# Plan: FreqDroid for desktop (macOS, Windows, Linux)

Status (2026-12-18): phases 0–2 done, phase 3 mostly, on the local `feature/desktop` branch.
`./gradlew :desktopApp:run` opens the app: bots, sync, the demo bot, Settings, the tray. Still to
do in phase 3 is listed under it. Next: phase 4, packaging.

A fourth entry point, `:desktopApp`, running the same Compose UI on the JVM. Why bother when
freqdroid.com/app exists: a desktop app has **no CORS** (the bot needn't send
`Access-Control-Allow-Origin`), keeps bots and passwords in the OS keychain instead of
localStorage, and can stay in the tray to show alerts from the bots' own websockets (no ntfy:
[alerts.md](alerts.md)).

Each phase ends in something that builds and passes `allTests`; phases 1–4 can land on `develop`
behind no flag because nothing ships until phase 6.

---

## Phase 0 — Libraries get a JVM target

Both are our own and have no `jvm()` today.

| Library | Today | Work |
|---|---|---|
| ChartLib (`~/AndroidStudioProjects/ChartLib`) | Android, iOS, Wasm | add `jvm()`; it's Compose, so mostly free. Release, update README snippets and CHANGELOG, check `maven-metadata.xml` |
| UmamiLib (`~/AndroidStudioProjects/UmamiLib`) | Android, iOS | add `jvm()` with a Ktor OkHttp (or Java) client; release |

Done when: FreqDroid can depend on both from a `jvmMain` source set.

## Phase 1 — The JVM target in the build

- `freqdroid.kmp-base.gradle.kts`: add `jvm("desktop")` (name the source sets `desktopMain`/`desktopTest`
  so they're not confused with Android's JVM). Host tests then run on desktop too.
- `freqdroid.kmp-compose.gradle.kts`: add `compose.desktop.currentOs` to `desktopMain`.
- `gradle/libs.versions.toml`: `ktor-client-okhttp` (already there), `sqldelight-sqlite-driver` (already
  there), `kotlinx-coroutines-swing`, `sentry` (JVM), `java-keyring`.
- `:core:analytics` gets the desktop target too (Sentry JVM + UmamiLib JVM).

Done when: `./gradlew compileKotlinDesktop` fails only on missing `actual`s.

## Phase 2 — The `actual`s (17 `expect`s)

Most are a JVM one-liner; the Wasm versions are a guide for "no such thing on this platform".

| Module | `expect` | Desktop `actual` |
|---|---|---|
| `:core:local` | `ioDispatcher` | `Dispatchers.IO` |
| `:core:remote` | `isFetchFailure` | `IOException` / `ConnectException` / `UnknownHostException` |
| `:core:notifications` | `defaultNtfyDeliveryMode` | direct ntfy (no relay — see phase 3) |
| | `shareGroupAllBots` | no-op (no widget/extension to share with) |
| | `relayDispatcher` | `Dispatchers.IO` |
| `:core:analytics` | `analyticsModule` | Sentry JVM + UmamiLib JVM |
| `:feature:common` | `getPlatform` | name/version from `System.getProperty("os.name")` |
| | `formatEpochMillis`, `formatDateLabel`, `localUtcOffsetMs` | `java.time` |
| | `PlatformRouteChrome` | pass-through, like Wasm (window title from route) |
| | `resizePointerIcon` | `PointerIcon(Cursor(E_RESIZE/N_RESIZE))` |
| `:feature:bot` | `rememberBotChannelSettingsLauncher`, `rememberAllBotsChannelSettingsLauncher` | no-op / hidden (no OS channels) |
| | `plainTextClipEntry` | AWT `StringSelection` |
| | `rememberNotificationPermissionRequester` | no-op (macOS asks on first notification) |
| | `platformNavHistory` | `null` (or mouse back button later) |

Done when: every module compiles for desktop and `allTests` passes, desktop included.

## Phase 3 — Platform services in `:desktopApp`

New module `:desktopApp` (`org.jetbrains.compose` application), `Main.kt` with `application { Window { … } }`,
its own Koin module like `:webApp`'s and `:shared`'s.

- **Storage:** SQLDelight `JdbcSqliteDriver` on a file in the per-OS app-data folder
  (`~/Library/Application Support/FreqDroid`, `%APPDATA%\FreqDroid`, `$XDG_DATA_HOME/freqdroid`).
  Schema migrations as on Android.
- **`SecureStore`:** `java-keyring` → macOS Keychain, Windows Credential Manager, Linux Secret Service.
  Fallback when Linux has no Secret Service (minimal WMs, some Flatpak setups): AES key in a
  `0600` file, and tell the user in Settings. Test both paths.
- **`NtfySubscriber`:** reuse the long-lived ntfy stream used by Android's direct mode; runs while the
  app runs. No FCM/APNs, so no push relay and no `PushTokenSource`/`PushKeyStore`.
- **Notifications:** Compose `Tray` + `TrayState.sendNotification` to start. Grouping/clearing
  (`NotificationClearer`) as no-ops. Later, if it looks poor: native (`osascript`/UserNotifications
  on Mac, `notify-send`/D-Bus on Linux, toast on Windows).
- **Tray / close behaviour:** closing the window keeps the app in the tray (setting, default on) so
  notifications keep coming; "Quit" in the tray menu. Start at login: optional setting, later.
- **App lock (`DeviceAuth`):** the PIN works as is; `DeviceAuth.isAvailable() = false` on desktop.
  Touch ID on Mac is a possible later extra (JNA to LocalAuthentication).
- **Usage stats / crash reports:** `UsageStats` with an `os` property (`macos|windows|linux`);
  Sentry through `CrashScrubber` like the others. Add a desktop note to docs/crash-reporting.md.
- **Window:** remembered size/position; minimum size the phone layout needs; wide layouts (rail,
  two panes) already exist and are what desktop will mostly show.
- **Menu bar (macOS):** About, Settings (⌘,), Quit; keyboard shortcuts for refresh (⌘R / Ctrl+R).

Found while doing phases 1–2, also for this phase:
- **App version:** `:core:analytics` reads it from the system property `APP_VERSION_PROPERTY`
  (`freqdroid.version`); `main()` sets it before Koin starts.
- **Notification settings wording:** `NtfySettingsContent` and `SettingsContent` choose between iOS
  and "everything else" (FCM, channels, the foreground service), so desktop shows Android's
  text. Give desktop its own branch (e.g. `Platform.isDesktop`), hide FCM and the channel buttons.
- **Database tests:** `:core:local`'s 19 SQLite tests are in `androidHostTest`; move them to a
  source set both JVM targets share so desktop's `JdbcSqliteDriver` is tested too.
- `kotlinx-coroutines-swing` (in the catalog) goes in `:desktopApp` for `Dispatchers.Main`.

Built in phase 3:
- `:desktopApp`: `Main.kt` (crash reports and Koin before the window, the window kept in
  `WindowPrefs`, the tray with Open and Quit, close to tray), `DesktopModule.kt` (the bindings).
- `:core:local`: `DesktopPaths` (the app-data folder, owner-only), `DesktopDatabaseDriverFactory`,
  `DesktopSecureStore` with `DesktopKeySource` (java-keyring 1.0.4; a `0600` key file without a
  keychain). The 19 database tests are in `src/jvmSharedTest`, run by both JVM targets.
- `:core:notifications`: `DesktopNtfySubscriber`, since 2026-12-18 a no-op: desktop shows alerts
  from the bots' websockets instead, with a tray menu of today's numbers ([alerts.md](alerts.md)).
- `:core:analytics`: `CrashReporting` on Sentry's JVM SDK, no host name (tested like Android's).
- Settings: desktop has Alerts instead of Notifications (`Platform.isDesktop`).
- macOS: the app's name in the menu bar, the title bar in the app's theme, a template tray icon
  (Android's `ic_notification`).

Left for phase 3, not yet done or not yet checked:
- An alert shown by the tray, and the tray menu (built; the same alerts checked in the web app).
- The chart, App lock with its PIN, and the Windows and Linux builds: not yet tried.
- Without a system tray (GNOME without AppIndicator) closing quits, so alerts are pop-ups in the
  window as on the web, and Settings → Alerts says so (`Platform.hasTray`, 2026-12-18).
- Windows' title bar follows the system's light/dark, not the app's theme.
- macOS menu (2026-12-18): the app menu's Settings… (⌘,) opens Settings, View → Refresh (⌘R)
  syncs every enabled bot (`MenuCommands`; only on macOS, where the menu bar is the system's).
- Touch ID / Windows Hello for App lock (`DeviceAuth`), later.

Done when: `./gradlew :desktopApp:run` works against `testBot/run.sh up` and the demo bot:
bot list, open trades, history, a chart, notifications, Settings, app lock.

## Phase 4 — Packaging

**Recommended: [Hydraulic Conveyor](https://hydraulic.dev)** — builds every OS's package from one Mac,
signs and notarizes, and ships auto-update. Free for open-source projects, paid otherwise; check
which applies. One `conveyor.conf` in the repo.

Alternative: Compose's `nativeDistributions` (jpackage) per OS — `.dmg`, `.msi`, `.deb`, `.rpm` —
needs a macOS, Windows and Linux machine/runner each (Gogs has no CI runners today), plus
signing/notarizing and an updater (Sparkle / WinSparkle / our own check) by hand.

Either way:
- Targets: macOS arm64 + x64, Windows x64, Linux x64 **and arm64** (FreqTrade bots often live on
  a Raspberry Pi).
- Bundled, trimmed JRE (`jlink` modules); expect ~60–100 MB per package.
- ProGuard on release, like Android's R8 — and the same smoke test on the minified build.
- Icons: `.icns`, `.ico`, PNG set from the existing artwork.
- `versionName`/`versionCode` from `ConfigData.kt`, like `syncVersionToIos`.

Chosen (2026-12-18): **Conveyor**, no Windows machine needed. `conveyor.conf` and
[desktop-release.md](desktop-release.md); `conveyor make site` builds Mac zips (Apple silicon,
Intel), Windows `freqdroid.exe` + MSIX, Linux `.deb` with an apt repo and a tarball, and the
download page. The Mac app from it starts and syncs, signed with the Developer ID certificate
(2026-12-18). Notarization: Apple rejected the first two with "Team is not yet configured for
notarization" (no issues in the app); Developer Programs Support has to turn it on for the team.
Not yet: Windows signing (phase 5), trying the Windows and Linux packages on those systems,
smaller packages (per-system Skia).

Done so far (2026-12-18), the part both tools share:
- `desktopApp/build.gradle.kts` `nativeDistributions`: name, version from `ConfigData`, bundle id
  `com.codeskraps.freqdroid.desktop`, finance category, Windows upgrade UUID (never change it),
  per-user MSI, the JRE's modules (the suggested ones plus `jdk.crypto.ec` for HTTPS, checked
  against freqdroid.com, Umami and ntfy.sh).
- Icons in `desktopApp/icons/`: squircles from the iPhone icon (`scripts/desktop-icons.py`),
  macOS's in Apple's 824/1024 grid.
- The bundled Java is Temurin 21 (`javaHome` from a toolchain; the foojay resolver in
  `settings.gradle.kts` downloads it once), whatever JDK runs Gradle.
- `-PdesktopTestBuild`: a package that behaves as a debug run and sends nothing.
- `./gradlew :desktopApp:packageDmg -PdesktopTestBuild` builds a 130 MB DMG (184 MB app) that
  starts and works with a fresh data folder.

Found:
- Conveyor (hydraulic.dev, checked 2026-12-18): free under an OSI licence with `app.vcs-url`
  set; builds all three from one Mac; Mac output is zipped `.app`s (no DMG), Windows MSIX,
  Linux `.deb` + apt repo and a tarball only (rpm and Flatpak "planned"); Gradle plugin
  `dev.hydraulic.conveyor` reads the Compose config. Flathub would be a separate manifest
  wrapping the tarball either way.

## Phase 5 — Signing and distribution channels

| OS | Signing | Channels |
|---|---|---|
| macOS | Developer ID Application cert (existing Apple account) + notarization | download on freqdroid.com only (Conveyor zips, Sparkle updates). Mac App Store: not planned (decided 2026-12-18: sandboxing moves the data, review delays every fix) |
| Windows | the Microsoft Store signs it (free); nothing paid (decided 2026-12-18) | the Microsoft Store, plus the portable zip on freqdroid.com; no website MSIX ([desktop-release.md](desktop-release.md)) |
| Linux | none for the app; GPG for an apt/rpm repo if we host one | see below |

### Linux: formats, not distros

| Format | Covers | Notes |
|---|---|---|
| **Flatpak on Flathub** | Ubuntu, Fedora, Mint, Debian, Arch, SteamOS, … | Main channel: store listing and updates. Manifest can wrap our release tarball; Secret Service through the portal; test the keyring fallback inside the sandbox |
| **AppImage** or **`.tar.gz`** | anything | the download on freqdroid.com |
| **`.deb`** | Debian, Ubuntu, Mint, Pop!_OS | Conveyor publishes an apt repo with updates |
| **`.rpm`** | Fedora, RHEL, openSUSE | optional; skip at first if Flatpak covers it |
| AUR | Arch | leave to the community |

Start with Flatpak + `.deb` + tarball; add `.rpm` if asked for.

## Phase 6 — Release process, site, privacy

- `website/`: a Desktop section on the download page (per-OS buttons, Flathub badge), home page copy,
  `website/README.md`. Conveyor's update site can live under freqdroid.com/desktop (nginx change in
  `website/nginx/freqdroid.com.conf` first).
- `PRIVACY.md` + `website/content/privacy/_index.md`: desktop sends crash reports and usage stats
  too (same services, same toggle). No store privacy forms, except Flathub's metadata
  (OARS content rating, permissions).
- CLAUDE.md "Release specifics": a **Desktop** bullet (build, sign, publish, Flathub PR), and
  `scripts/deploy-desktop.sh` like `deploy-web.sh`. The `release` skill gains the step.
- Smoke test per release on macOS (here), Windows and Linux (VMs: UTM / a Linux box), the minified
  build each time.
- `docs/desktop.md` replaces this plan once built: how to run, package, sign; the keyring fallback.

---

## Rough effort

| Phase | Estimate |
|---|---|
| 0 Libraries | ½–1 day |
| 1 Build | ½ day |
| 2 `actual`s | 1 day |
| 3 Platform services | 2–3 days |
| 4 Packaging | 1–2 days |
| 5 Signing + Flathub | 1–2 days, plus Flathub review wait |
| 6 Release process | ½–1 day |

## Open questions

1. Conveyor's licence: is FreqDroid open source enough for the free tier, or pay / go jpackage?
2. ~~Windows signing~~: the Microsoft Store signs it; nothing paid (2026-12-18).
3. ~~Stores~~: Microsoft Store yes; Mac App Store no, the notarized download only (2026-12-18).
4. Close-to-tray as the default?
5. Linux arm64 from day one?
