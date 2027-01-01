# Privacy Policy

**Effective date:** 28 December 2026 (questions and deletion requests by email)

FreqDroid is a client for self-hosted [FreqTrade](https://freqtrade.io/) bots. Your privacy matters — here is exactly what the app does and does not do with your data.

## Summary

FreqDroid has **no accounts and no advertising**, and FreqDroid's developers never receive your trading data. The app talks to your own bots, and only to other services when you turn on a feature that needs them: ntfy, or the FreqDroid push relay (with Google Firebase Cloud Messaging on Android, Apple Push Notification service on iPhone). It counts which screens are used, anonymously, to improve the app, which you can turn off in Settings (see *Usage statistics*), and reports its own crashes (see *Crash reports*), both to servers run by the developer. Neither ever includes your bots' addresses, names or logins, your notification settings, push tokens, or your trades, pairs and balances. Each is described below. FreqDroid is available for Android and iPhone, as a desktop app for macOS, Windows and Linux, and as a web app; where they differ, this policy says so.

## Data stored on your device

- **On-device database (SQLDelight):** your bots' URLs and usernames, cached trades, fills and statistics, notification history, and app settings (theme, navigation mode, notification preferences, your usage statistics choice).
- **Passwords are encrypted, never stored in the database.** Bot passwords and your ntfy password are encrypted with a key held in the Android Keystore (on iOS: the Keychain). If you use the push relay, its device key pair and access token are kept in encrypted storage too (on iPhone: a Keychain group shared only with FreqDroid's own notification extension, never backed up or synced).
- **Backups.** On Android, backup is turned off, so FreqDroid's data is not copied to Google Drive backups or to a new phone during device transfer. On iPhone, the database (bot URLs and usernames, cached trades, settings) is part of your iCloud or computer backup, as other apps' data is; you can turn iCloud Backup off for FreqDroid in iOS Settings. Passwords are not in the backup: they stay in this iPhone's Keychain only, so after restoring to a new phone you enter them again.

This data stays on your device except as described under "Network communication".

## Network communication

- **Your FreqTrade bots.** The app fetches trades, balances and status from the bot URLs you add. From a FreqTrade server in webserver mode it fetches your saved backtests, strategy names and candles instead, and sends it the backtests you ask it to run, the pairs, timeframes and dates of the candles you ask it to download, your notes and what you delete; that goes to your server and nowhere else. On the device it keeps the profit of the backtests you opened or ran, the indicators you chose for a strategy's chart, and what you last filled in to run one or to download candles. It signs in with your bot username and password once and then uses the session token FreqTrade issues; for older bots without token sign-in it sends the username and password with each request. While the app is open, it also keeps a websocket to each enabled bot that supports one (FreqTrade API 2.20+), signed in with the same token, so trades and bot state update live; on a phone it closes when the app goes to the background, while the web app keeps it as long as its page is open, for its alerts. Alerts are made in the app from what your bots send; nothing about them goes anywhere else. When a bot uses plain `http://` over the internet, the app warns you that this traffic is not encrypted.
- **ntfy servers** — only if you enable ntfy notifications, to receive trade events from the ntfy server you configure.
- **Demo bot** — "Try the demo bot" on the Add Bot screen adds a bot that is simulated inside the app. Its trades and data never leave the phone; usage statistics only count that the demo bot was added.
- **FreqDroid push relay** (`push.freqdroid.com`) — only if you choose push delivery (**FCM** on Android, **Push** on iPhone) and tap **Register**. The app then obtains a push token — on Android from Google Firebase Cloud Messaging, on iPhone from Apple's Push Notification service — and sends it, with your device's public key, to the relay. The relay stores that push token, the public key, a random device token (the webhook URL you give your bot), a hash of a management secret, the platform (Android, or iPhone with its push environment) and timestamps. When your bot sends a webhook, the relay encrypts the message to your device's key straight away and forwards it through Firebase (Android) or straight to Apple (iPhone); it does not store or log message contents, and Google or Apple only see the encrypted message. On iPhone the notification travels with the placeholder text "New notification from your bot", which FreqDroid replaces with the decrypted message on your phone. Switching to ntfy or tapping Unregister deletes the registration; devices unused for 365 days are deleted automatically. The relay reports its own server errors to the developer's self-hosted error tracker (GlitchTip), with push tokens, device identifiers, keys, webhook contents, request headers and IP addresses removed.
  - *Versions before 3.3.1* also registered with the relay at first start even when FCM was not chosen. 3.3.1 removes those registrations when it starts.

- **Usage statistics** (`umami.codeskraps.com`) — unless you turn them off, see below.
- **Crash reports** (`crash.codeskraps.com`) — when the app crashes, see below.

No other data is sent to FreqDroid developers or any third party.

## Usage statistics

The app uses [Umami](https://umami.is), a privacy-focused analytics tool, on a server run by the developer (`umami.codeskraps.com`). It records **which screens and features are used**: which screen was opened (for example the bot comparison, a bot's chart or Settings) and that a bot was added, with whether it was the demo bot.

Usage statistics are **on unless you turn them off**: Settings → Privacy → Usage stats. The app sends nothing until it has read that choice, and while it's off it sends no usage statistics at all. Development builds never send them.

Each event carries:

- the screen's name (the same for everyone, such as `stats/profit`) and, for an added bot, whether it was the demo bot;
- the app version, your phone's operating-system version and model, whether it's a phone or a tablet, its screen size, and its language.

It **never** includes a bot's address, name, username or password, your ntfy server or topics, the webhook URL, a push token, or any trade data: pairs, amounts, prices, profits or balances. It carries no install, device or user id. Umami doesn't use cookies or fingerprinting, and the data isn't sold or shared. The server sees your IP address for each request, as any web server does; Umami doesn't store it, but uses it to estimate an approximate country, region and city for the statistics, and, with the phone details above, to group events into visits. That estimate is the only location the app collects: it never asks for or reads your phone's location.

## Crash reports

When the app crashes, it sends a report to [GlitchTip](https://glitchtip.com), an error-tracking tool, on a server run by the developer (`crash.codeskraps.com`), through Sentry's software for Android or for iOS. On iPhone the report is sent the next time you open the app. A report contains:

- what went wrong: the error and where in the app's code it happened;
- the app version, your phone's model and manufacturer, operating-system version, screen size, and technical state such as free memory and storage, battery level and whether it's charging or online.

It **never** includes your bots' addresses, names or logins, your ntfy server or topics, the webhook URL, push tokens or trade data: these, the bots' answers, pair names, host names and IP addresses are removed from error messages before a report is sent, and the app sends no record of what you did before the crash (no screens, taps or requests, and on iPhone no reports of failed requests), no screenshots and no time zone or language. Reports carry no identifier for you or your device and aren't linked to the usage statistics. The server sees your IP address as any web server does; GlitchTip keeps it with its last part removed. Crash reports are only sent by the published app (not by development builds); they are used only to fix the app, and aren't sold or shared. The Usage stats switch doesn't turn them off. These are separate from the push relay's own error reports described above.

## The web app

FreqDroid also runs in a web browser, from [freqdroid.com/app](https://freqdroid.com/app/) or from a copy you run yourself ([freqdroid.com/web](https://freqdroid.com/web/)). It works as described above, with these differences:

- **Stored in your browser.** Your bots' URLs and usernames and your settings are kept in the browser's storage for the site the app was opened from. Passwords are encrypted with a key the browser creates and won't export (Web Crypto, kept in the site's IndexedDB). Trades and statistics are kept only while the page is open. Clearing the site's data in your browser deletes all of it. The address bar names the screen you're on (a bot's number, a pair, a backtest's file and strategy), so your browser's own history keeps those addresses; the app sends them nowhere.
- **It talks only to your bots.** The web app sends no crash reports, and its alerts come from your bots' websockets, shown in the page or, if you turn them on, as your browser's own notifications, so it never contacts ntfy, the push relay, Firebase or Apple. If you run your own copy with Docker and list your bots in it, that copy passes your requests on to those bots; it runs on your machine and sends nothing to the developer.
- **A count of visits, on freqdroid.com only.** Each time the copy at freqdroid.com/app is opened, it tells the developer's Umami server (`umami.codeskraps.com`) that the page was opened: its address (`/app/`), the page that linked to it, and your browser's language and screen size. The page title it sends is always "FreqDroid", never the screen's, which can name a bot or a pair. Umami works out the browser, operating system and an approximate country from the request, as described under *Usage statistics*, and keeps no IP address. It uses no cookies and includes nothing about your bots or trades. Turning off Settings → Privacy → Usage stats stops it from the next time you open the app. Copies you run yourself never send it.
- **Loading it from freqdroid.com.** The developer's server sends the app's files to your browser. Like any web server, it logs each request with your IP address, kept for 14 days for security and then deleted. Your bots' addresses, logins and trades never go through freqdroid.com: the page talks straight to your bot.

## The desktop app

FreqDroid also runs as a desktop app for macOS, Windows and Linux, downloaded from [freqdroid.com/desktop](https://freqdroid.com/desktop/), or on Windows from the Microsoft Store. It works as described above, with these differences:

- **Stored on your computer.** The database (your bots' URLs and usernames, cached trades and statistics, settings) is a file in FreqDroid's folder, which only your user account can read: `~/Library/Application Support/FreqDroid` on macOS, `%APPDATA%\FreqDroid` on Windows, `~/.local/share/freqdroid` on Linux. Passwords are kept beside it, encrypted with a key held in the system's keychain (the macOS Keychain, Windows Credential Manager, or the Secret Service on Linux); on a Linux system without one, the key is a file in the same folder that only your account can read. FreqDroid turns off nothing in your computer's own backups (Time Machine, File History and the like), so they may copy the folder, with the passwords still encrypted.
- **It talks to your bots, and keeps listening.** While the app runs, its window closed too, it keeps the websocket to each enabled bot open, for its alerts, and fetches a bot's trades after a trade event, for the tray menu's figures. Alerts are shown by your system's notifications; they're made on your computer and go nowhere else. The desktop app never contacts ntfy, the push relay, Firebase or Apple's push service.
- **Usage statistics and crash reports** work as described above, with the same switch, but describe a computer: the operating system and its version, the processor type (such as x86_64 or aarch64), the screen size and the language instead of a phone's model. Crash reports carry the operating system, its version, the processor type and the version of Java the app runs on, and the computer's name is never included.
- **Updates.** The app checks freqdroid.com/desktop for a newer version: on macOS from time to time (Sparkle), on Linux through apt if you installed the `.deb` (the tarball and the portable Windows zip never check). Those requests carry the app's version and your system, and freqdroid.com logs them with your IP address like any other request, kept for 14 days and then deleted. On Windows, the Microsoft Store installs and updates the app, under Microsoft's own privacy statement; the developer only sees Microsoft's anonymous download and crash totals. Everything else comes from freqdroid.com only.

To delete everything the desktop app keeps, quit it, delete the app, and delete its folder (above) and the "FreqDroid" entry in your system's keychain.

## Deleting your data

FreqDroid keeps your data on your phone. The only data held anywhere else that can be tied to you is your push-relay registration, and only if you chose push delivery (FCM on Android, Push on iPhone). Usage statistics and crash reports carry no identifier, so they can't be found and deleted for one person; Umami keeps the events without your IP address, and GlitchTip deletes crash reports after 90 days. To stop sending usage statistics, turn off Settings → Privacy → Usage stats.

- **Push-relay registration** (push token, public key, device token, management-secret hash, timestamps): in FreqDroid open **Settings → Notifications → Edit** and tap **Unregister**, or switch the transport to **ntfy**. The relay deletes the registration straight away. Uninstalling the app does not reach the relay, so do this first. Registrations unused for 365 days, or whose push token (Firebase or Apple) has stopped working for 30 days, are deleted automatically. The relay's encrypted server backups keep copies for up to six months, then they are deleted too.
- **Everything on your phone** (bots, cached trades, settings, encrypted passwords): uninstall FreqDroid, or use **Android Settings → Apps → FreqDroid → Storage → Clear storage**. On iPhone, delete the app; its iCloud backup can be deleted from your iCloud storage in iOS Settings.

If you can no longer open the app and want a relay registration removed, write to [apps@codeskraps.com](mailto:apps@codeskraps.com) with the webhook URL you gave your bot. It ends in the code that identifies the registration, so don't post it publicly.

## Third-party services

- **Google Firebase Cloud Messaging** (Android) carries push-relay notifications. It is used only after you choose FCM delivery; until then the app does not request a push token or contact Firebase. Firebase is governed by [Google's privacy policy](https://policies.google.com/privacy).
- **Apple Push Notification service** (iPhone) carries push-relay notifications, encrypted. It is used only after you choose Push delivery; the iPhone app contains no Firebase or other Google code. Governed by [Apple's privacy policy](https://www.apple.com/legal/privacy/).

FreqDroid does not include any ad networks. Usage statistics (Umami) and crash reports (GlitchTip, through Sentry's open-source software) go to servers run by the developer, not to a third party.

## Permissions

### Android

| Permission | Purpose |
|---|---|
| `INTERNET` | Connect to your FreqTrade bots, ntfy servers and, if you use it, the push relay |
| `ACCESS_NETWORK_STATE` | Wait for a network connection before background polling and push registration |
| `POST_NOTIFICATIONS` | Show trade notifications |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_DATA_SYNC` | Keep the ntfy notification stream alive in the background (Live mode) |
| `RECEIVE_BOOT_COMPLETED` | Restart scheduled notification polling after a reboot |
| `WAKE_LOCK` | Let background polling finish (Scheduled mode) |
| `com.google.android.c2dm.permission.RECEIVE` | Receive push-relay messages from Firebase Cloud Messaging (FCM delivery only) |

### iPhone

| Capability | Purpose |
|---|---|
| Background App Refresh | Poll ntfy for notifications, and fetch your bots' figures for the home-screen widgets, while the app is in the background |
| Notifications | Show trade notifications (iOS asks first) |
| Push Notifications | Receive push-relay notifications from Apple (Push delivery only); a notification extension decrypts them on the phone |
| Local Network | Reach bots on your home network (iOS asks the first time) |
| Keychain | Store bot and ntfy passwords encrypted, on this device only |

No permission is used for data collection or profiling.

## What FreqDroid does **not** do

- Collect advertising IDs, or any device identifier other than the push token described above (push delivery only)
- Read your phone's location (usage statistics only estimate a country, region and city from the IP address, as described above)
- Access your contacts, camera, or microphone
- Profile you or build user segments: usage statistics are anonymous counts
- Display advertisements
- Share or sell any data to third parties

## Children's privacy

FreqDroid is not directed at children under 13 and does not knowingly collect data from children.

## Changes to this policy

If this policy changes, the updated version will be posted here and on [freqdroid.com/privacy](https://freqdroid.com/privacy/) with a revised effective date.

## Contact

If you have questions about this policy, write to [apps@codeskraps.com](mailto:apps@codeskraps.com).
