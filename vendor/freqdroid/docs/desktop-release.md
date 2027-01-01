# Desktop packages (Conveyor)

The desktop app ships for macOS (Apple silicon and Intel), Windows and Linux, all built on one Mac
by [Hydraulic Conveyor](https://conveyor.hydraulic.dev). It is free for FreqDroid because the
project is MIT-licensed with a public repository (`app.vcs-url` in `conveyor.conf`).

## What users download

From the website's desktop page, freqdroid.com/desktop (`website/content/desktop/_index.md`, laid
out by `website/layouts/desktop/list.html`), which links Conveyor's files beside it. It reads their
version from `/desktop/metadata.properties`; `[params.desktop]` in `website/hugo.toml` says whether
the Mac (`macLive`) and the Microsoft Store listing (`storeLive`) are offered yet. Conveyor's own
`download.html` isn't published:

| System  | File                                   | What the user does                                  | Updates                       |
|---------|----------------------------------------|-----------------------------------------------------|-------------------------------|
| macOS   | `freqdroid-<v>-mac-<cpu>.zip`          | Safari unzips it; drag FreqDroid to Applications    | Sparkle, in the app           |
| Windows | Microsoft Store (the page's button)    | Install from the Store                              | The Store                     |
| Windows | `freqdroid-<v>-windows-amd64.zip`      | Unzip and run `FreqDroid.exe`; Run anyway once      | None: download the new one    |
| Linux   | `.deb` in `debian/` (adds an apt repo) | Install it; `apt upgrade` updates it                | apt                           |
| Linux   | `freqdroid-<v>-linux-amd64.tar.gz`     | Unpack and run `bin/freqdroid`; any distro          | None: download the new one    |

Every package has its own Java (Temurin 21), so users install nothing else.

## One-time setup on the build Mac

1. Conveyor in `~/Applications/Conveyor.app`, with `~/.local/bin/conveyor` a two-line script that
   runs `~/Applications/Conveyor.app/Contents/MacOS/conveyor` (a symlink breaks its launcher).
   Its licence was accepted on 2026-12-18 (`--agree-to-license=1`). The record is in
   `~/Library/Caches/Hydraulic`: after that cache is emptied, a build stops at the agreement until
   `conveyor --agree-to-license=1 json` is run once (2026-12-30, with the user's OK).
2. The root key: `conveyor keys generate` put it in the login Keychain ("Hydraulic Conveyor Root
   Key", account = the path of `~/Library/Preferences/Hydraulic/Conveyor/defaults.conf`, so that
   file must stay where it is). Every signing key derives from it, including the one apt and
   Sparkle check updates against: **keep a copy in the password manager**. Lose it and installed
   apps can't take updates.
3. Apple (done 2026-12-18): the **Developer ID Application** certificate (team 7NS72XPVSX, until
   2028-01-17) made from Conveyor's `apple.csr`, as `apple.cer` next to `defaults.conf`. Only the
   Account Holder can create one (developer.apple.com → Certificates → + → Developer ID
   Application, G2 Sub-CA): the App Manager API key gets "This operation can only be performed by
   the Account Holder". `defaults.conf` (mode 600, not in any repo) has
   `app.mac.certificate` and `app.mac.notarization { issuer-id, key-id, private-key }`, the
   App Store Connect API key fastlane uses (`~/.config/app-store-connect/`, see
   `~/Repos/mysystem/appstore/README.md`). Renew the certificate from the same CSR before it
   expires: Conveyor's key stays the same.

   The first notarization (2026-12-18) came back Rejected: "Team is not yet configured for
   notarization", with no issues in the app. Apple's Developer Programs Support turns it on
   (developer.apple.com → Contact Us → Development and Technical → Other Development or
   Technical Questions). Check with `xcrun notarytool history` and `notarytool log <id>`, with
   the same API key.
4. Windows: without a code-signing certificate Conveyor signs with its own key, and Windows users
   have to run `install.ps1` (from the download page, in PowerShell), which trusts that certificate
   first. Decided 2026-12-18: nothing paid. The free way to a signed Windows app is the Microsoft
   Store: an individual developer account costs nothing (identity check in Partner Center), and
   the Store signs the MSIX Conveyor builds and updates it. Account verified and the name
   reserved on 2026-12-18 (publisher "Carles Sentis", Store ID 9N7RHW7X8W64, package family
   `CarlesSentis.FreqDroid_6k6g27kd6wxta`); its identity is `app.windows.store` in
   `conveyor.conf`. Submission 1 (4.9.0) went live on 2026-12-28. Every version is uploaded by hand
   ([below](#submitting-a-store-update)). To automate it, not set up: an Azure AD app in Partner Center (role Manager (Windows)) whose
   `tenant-id`, `client-id` and `client-secret` go in `defaults.conf` as `app.windows.store.*`,
   then `conveyor make ms-store-release`. `app.revision` must stay 0. Conveyor says a Windows
   install can't move between the website's MSIX and the Store's, so the website offers none:
   the desktop page's Windows button is the Store listing, and `scripts/deploy-desktop.sh`
   uploads only the portable zip of the Windows files `make site` builds. The zip installs nothing, so it doesn't clash with the Store's install;
   it doesn't update itself, and SmartScreen asks once (More info → Run anyway). Paid ways, not taken:
   Azure Artifact Signing (about $10 a month) or an OV certificate. SignPath's free open-source
   signing wants builds from a public CI, which Gogs doesn't have.

## Microsoft Store listing

The text is in `fastlane/metadata/windows/en-GB/` (no fastlane lane: pasted into Partner Center →
FreqDroid → Submission → Store listings → English (United Kingdom)): `description.txt`,
`short_description.txt`, `product_features.txt` (one per line, up to 20 of 200 characters),
`search_terms.txt` (up to 7). Filled in by hand there:

- Properties: category Personal finance; privacy policy https://freqdroid.com/privacy/; website
  https://freqdroid.com; support https://freqdroid.com/support/. Product declarations: none of
  the boxes (no accessibility claims, no pen or Kinect).
- Age ratings: the IARC questionnaire, answered as the App Store's ([app-store.md](app-store.md)):
  no or none everywhere (no user chat or content sharing, no purchases, no location sharing).
- Pricing and availability: free, every market, public.
- Screenshots: at least one PNG, 1366×768 or larger, up to 10, uploaded one at a time. The
  listing has the website's `website/static/shots/web-{workspace,trade,stats,summary}.webp` as
  PNG (`sips -s format png`), 1600×1000: the same app without a window frame.
- Done 2026-12-18 for submission 1: everything but the package (the listing language is plain
  English, as the MSIX declares `en`).
- No links to freqdroid.com/get/ or any other page that offers downloads: submission 1 first failed
  certification on policy 10.1.5 for that link. That's why the source code link goes to the project's
  `/files/` page, not to its front page, which lists the other downloads.

### Submitting a Store update

With each release, after the tag, from `main`. Run it after `scripts/deploy-desktop.sh`, which empties `output/`:

```shell
./gradlew :desktopApp:desktopJar
conveyor make windows-msix          # output/freqdroid-<v>.x64.msix
```

1. Partner Center → FreqDroid → **Start update** copies the live submission.
2. Packages: add the new `.msix` and remove the old one. The "restricted capabilities require
   approval: runFullTrust" warning shows on every upload and is expected for this app.
3. Submission options: check that the reason for `runFullTrust` is still filled in, if the page asks
   for it (before the new package is added it doesn't show the field).
4. Store listing (English): paste what changed in `fastlane/metadata/windows/en-GB/`, replace the
   screenshots the release changed (delete all and upload in order: a new one goes last), and fill in
   "What's new in this version" from the `release-notes/` of every version since the Store's last one,
   without the Android-only lines.
5. Submit for certification. The update goes live by itself once it passes.

## Building

```shell
./gradlew :desktopApp:desktopJar     # Conveyor reads this jar; it doesn't run Gradle's build
conveyor make site                   # everything, into output/ (about 6 minutes)
```

To try a package without it sending usage stats or crash reports:

```shell
FREQDROID_TEST_BUILD=true conveyor make site
```

`output/` is not in git.

### A Mac app for this Mac

Signed but not notarized, which a Mac only minds for downloads:

```shell
./gradlew :desktopApp:desktopJar
conveyor -K "app.machines=[mac.aarch64]" make -o /tmp/freqdroid-mac mac-app
```

Copy `FreqDroid.app` from there to Applications. Check that its window opens, not only that it runs:
a launch crash leaves the process alive. `./gradlew :desktopApp:run` doesn't stand in for this, since
only the signed app is held to macOS's library checks.

## Publishing

With each release, after the tag, from `main` (CLAUDE.md, Release specifics):

```shell
scripts/deploy-desktop.sh
```

It builds as above (refusing a `FREQDROID_TEST_BUILD`), says whether the Mac app is notarized,
uploads the packages to `/var/www/freqdroid-desktop` on `me` and then the update metadata that
points at them (appcasts, the apt index, `metadata.properties`), keeps the previous release's
packages a week, and checks the URLs. nginx serves them under freqdroid.com/desktop/, and
`/desktop/` itself from the website's Hugo page (`website/nginx/freqdroid.com.conf`). Conveyor reads the live site's
`metadata.properties` to know which versions were published, so never delete it there.

While Apple hasn't notarized the Mac app, release with `NO_MAC=1 scripts/deploy-desktop.sh`:
Conveyor builds only the Windows and Linux machines (`-K app.machines=…`; a plain `make site` waits
at "Waiting for approval" until Apple has notarized the Mac zips), nothing of the Mac is uploaded,
and the website's page shows the Mac as coming while `macLive` is false (4.9.0 shipped that way).
Once notarization works, run it without `NO_MAC` from the same tag to add the Mac, then set
`macLive = true` and push `main`. `storeLive` is true since 4.12.0.

Updates find installed apps by their identity, not their file: the same bundle id, Conveyor's
root key and the same Developer ID certificate. A Mac app installed before notarization worked
keeps working, and Sparkle replaces it with the next, notarized version; nobody reinstalls.

## Sizes, and what could shrink them

About 170 MB per package. The two biggest jars are Skia's native code for every system
(`skiko-awt-runtime-all`, 43 MB, where one system's is about 13 MB) and the extended Material
icons (37 MB). Per-system Skia inputs (`app.<os>.<cpu>.inputs`) and dropping or shrinking the
icon set would save about 60 MB each.

## jpackage, still there

`./gradlew :desktopApp:packageDmg` (or `packageMsi`, `packageDeb` on those systems) builds through
the Compose plugin's `nativeDistributions` in `desktopApp/build.gradle.kts`: a DMG for local
tests (`-PdesktopTestBuild`). Releases go through Conveyor.
