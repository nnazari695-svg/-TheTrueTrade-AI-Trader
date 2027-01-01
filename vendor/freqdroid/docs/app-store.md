# App Store listing

FreqDroid on the App Store: app id **6834137929**, bundle id `com.codeskraps.freqdroid`, team
`7NS72XPVSX`, primary language English (U.K.), iPhone and iPad (iPad
from the version after 4.4.0; Apple doesn't let an app drop iPad once it has shipped with it). Account, API key, signing and the lanes
are in `~/Repos/mysystem/appstore/README.md`.

## What the lanes upload

`LC_ALL=en_US.UTF-8 fastlane ios metadata` (`fastlane/AppStoreFastfile`) uploads, for the version in
`iosApp/Configuration/Config.xcconfig`, and renames App Store Connect's version to it (1.0 → the
release's versionName):

| Field | File |
|---|---|
| Name (30) | `fastlane/metadata/ios/en-GB/name.txt`: "FreqDroid" |
| Subtitle (30) | `subtitle.txt`: "Monitor your trading bots" |
| Promotional text (170) | `promotional_text.txt` |
| Description (4000) | `description.txt`: the Play text for iOS (Keychain, ntfy or the push relay, the widgets, the demo bot) |
| Keywords (100) | `keywords.txt`: generic terms plus `freqtrade`, the open-source server the app is a client for (the App Store searches only name, subtitle and keywords) |
| Support URL | `support_url.txt`: `https://freqdroid.com/support/` |
| Marketing URL | `marketing_url.txt`: `https://freqdroid.com/` |
| Privacy Policy URL | `privacy_url.txt`: `https://freqdroid.com/privacy/` |
| Copyright | `fastlane/metadata/ios/copyright.txt`: "2026 Carles Sentis" |
| Category | `primary_category.txt` FINANCE, `secondary_category.txt` UTILITIES |
| Screenshots, iPhone 6.9" | `fastlane/screenshots/ios/en-GB/iphone69-{1-open-trades,2-chart,3-general,4-balance,5-cumulative-profit,6-menu}.png` (1320×2868, no alpha), from the demo bot. They go in the "large display" slot; the required medium one is scaled from them |
| Screenshots, iPad 13" | `ipad13-{1-workspace,2-trade,3-pairs-chart,4-stats,5-settings}.png` (2752×2064 landscape, no alpha): the panes and the bot workspace. Required since the app supports iPad |
| Screenshots, iPhone Duo | `duo-outer-{1-bot,2-chart,3-trade,4-stats}.png` (1398×2034, the outer screen; the inner one can't be captured in the simulator) |

One locale, en-GB, as on Play: the app is in English only. No en-US: the US store shows en-GB.
`fastlane ios submit` sends the same plus the build, and submits for review with manual release.

"What's New": none for the first version. From the second version on it comes from
`release-notes/v<versionName>/en-GB.txt` (`IOS_APP[:locales]`), so write those notes for both
platforms.

## By hand in App Store Connect

App Store Connect → Apps → FreqDroid. Done once; the answers stay for later versions.

### General → App Information

- **Content Rights:** "No, it does not contain, show, or access third-party content". The app shows
  the user's own bot's data from the user's own server; it fetches nothing from anyone else.
- **Age Ratings:** Set Up Age Ratings, answering every question **No** or **None**:
  - In-App Controls: Parental Controls No, Age Assurance No.
  - Capabilities: Unrestricted Web Access No (links open in Safari, there's no in-app browser),
    User-Generated Content No, Messaging and Chat No, Advertising No.
  - Mature Themes, Medical or Wellness, Sexuality or Nudity, Violence: None.
  - Chance-Based Activities: Gambling No, Simulated Gambling None, Contests No, Loot Boxes No.
  - Result 4+. "Made for Kids": No.
- **Category:** Finance, secondary Utilities (the lane sets them too).
- **License Agreement:** Apple's Standard License Agreement (as it is).

### Monetization → Pricing and Availability

- **Price:** USD 0.00 (Free).
- **Availability:** all countries or regions **except China mainland**, which doesn't allow
  cryptocurrency trading apps.
- **iPhone and iPad Apps on Apple Silicon Macs** and **Apple Vision Pro:** turn off. Not tested
  there.

### Trust & Safety → App Privacy

- **Privacy Policy URL:** `https://freqdroid.com/privacy/`.
- **Data collection:** "Yes, we collect data from this app". Then these types, each **not linked
  to the user** and **not used for tracking**:

  | Category → type | Used for | Why |
  |---|---|---|
  | Location → Coarse Location | Analytics | Umami estimates a country, region and city from the IP |
  | Usage Data → Product Interaction | Analytics | Umami: screens opened, bot added (demo or not) |
  | Diagnostics → Crash Data | Analytics | GlitchTip crash reports |
  | Identifiers → Device ID | App Functionality | The APNs push token, sent to push.freqdroid.com when the user picks Push and registers. Only from the release with the push relay on iPhone: don't add it before that version is submitted |

  Everything else: not collected. The user's own bots and ntfy server aren't collection (the data
  never reaches the developer), and webhooks pass through the push relay sealed to the phone's key
  without being stored (no "Other User Content"). Then
  **Publish**. This matches `iosApp/iosApp/PrivacyInfo.xcprivacy` and `PRIVACY.md`; change all
  three together, and the Play Data safety form for Android (CLAUDE.md → Privacy).

### Distribution → iOS App → the version

- **Header and Search Results:** upload `branding/store/appstore-header.png` (5244×2950, no text, so no
  translations) to both the Header and the Search Results slots. Re-make it with
  `python3 branding/store/make-appstore-header.py` after new screenshots.
- **App Review Information:**
  - Sign-in required: **off** (the demo bot needs none). Apple's automated check sees the Add Bot
    screen's username and password and rejected 3.8.0 under 2.1 "submitted without a demo account".
    The notes' first paragraph is there for that. If it happens again, reply in App Review that the
    app has no accounts (the login is the user's own server), point to the demo bot, and resubmit.
  - Contact: your name, phone and email (`apps@codeskraps.com`).
  - Notes (paste):

    ```
    No sign-in needed: FreqDroid has no accounts. The address, username and password on the Add Bot screen are for the user's own FreqTrade server; to review without one, tap "Try the demo bot" at the bottom of that screen.

    FreqDroid is an independent, open-source client for FreqTrade, the open-source trading bot that people run on their own server. The app connects to the user's own bot through the bot's REST API to show its trades and statistics and to send it commands. It does not connect to any exchange, hold funds or keys, offer accounts, or trade by itself: every trade is made by the user's own bot, on the user's own server.

    To review it without a FreqTrade server: on the first screen (Add Bot), tap "Try the demo bot" at the bottom. This adds a simulated dry-run bot that runs entirely inside the app, with made-up prices and about 30 days of trades. Every screen works with it: the Bots, Pairs and Stats tabs, the bot's own screen (Positions, Orders, Fills, Closed and Pairs, and its ⋮ menu), the Chart, and the trade actions (on the bot's screen, tap a position's actions button → Trade → Exit). The demo bot's trades and data never leave the device.

    The app has no advertising. Anonymous usage statistics (self-hosted Umami, can be turned off in Settings) and crash reports (self-hosted GlitchTip) never include the user's bots, logins or trades. Notifications come from the user's own ntfy server, or, if they pick Push in Settings → Notifications, from the FreqDroid push relay (push.freqdroid.com), which forwards their bot's webhooks through Apple's push service encrypted for that device; a notification service extension decrypts them on the phone. NSAllowsArbitraryLoads is set because many users run their bot on their home network over plain http; the app warns when a bot uses unencrypted http over the internet.
    ```

- **Version Release:** "Manually release this version" (the lane sets it).
- **Build:** the lane picks it at `fastlane ios submit`, from TestFlight.

### Retaking the screenshots

From a Debug build in the iPhone 17 Pro Max simulator (dark appearance), with the demo bot (Add Bot →
Try the demo bot) and the strategy's plot config (Chart → gear → + → download icon → name it → ✓,
then pick it on the chart). Status bar first: `xcrun simctl status_bar <udid> override --time 9:41
--batteryState discharging --batteryLevel 100 --cellularMode active --cellularBars 4 --wifiBars 3
--dataNetwork wifi --operatorName ''`, and launch with `xcrun simctl launch <udid>
com.codeskraps.freqdroid -AppleLanguages '(en-GB)' -AppleLocale en_GB` (no "◀ app" breadcrumb).
Capture with `xcrun simctl io <udid> screenshot`, then convert to RGB (the captures have alpha).
The demo's trades follow the clock, so open trades and profit differ from one day to the next.

iPad: the iPad Pro 13-inch simulator in landscape, the same status bar and launch. Duo: the iPhone Duo
simulator closed (`set_posture closed` in the simulator tool), which lights the outer screen. Both
from the same Debug build; deliver picks each set's slot by its size.

### Not needed

- Export compliance: `ITSAppUsesNonExemptEncryption` is NO in the Info.plist, so no question. The
  app's encryption is the system's only: HTTPS through the system's networking, and Apple's
  CryptoKit (X25519 and HPKE) for the push relay's end-to-end encryption, which Apple treats as
  typically exempt ([Apple](https://developer.apple.com/documentation/security/complying-with-encryption-export-regulations)).
  Don't add a crypto library to the iOS app (that's why it isn't libsodium, as on Android): it
  would need export compliance documentation, and in France an ANSSI declaration.
- In-App Purchases, Subscriptions, Game Center, In-App Events: none.
- App Accessibility (Accessibility Nutrition Labels): optional; can be answered later.
