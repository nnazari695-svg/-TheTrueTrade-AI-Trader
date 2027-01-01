# freqdroid.com

The app's website: a Hugo site, deployed by the Gogs `post-receive` hook
(`~/Repos/mysystem/me/freqdroid-deploy/`) on every push to `main`. The hook checks out the whole
tree, so the site can read files outside `website/`. Preview with `hugo server -s website`.
The production server runs Hugo 0.123, so stay with template functions it has.

The layout is shared with hyprr.cat (`~/AndroidStudioProjects/Hyprr/website`): a fix to one
usually applies to the other.

## Where things are

| What | Where |
|---|---|
| Home page copy (hero, feature rows, web app and wide screens, notifications, setup steps, security, call to action) | front matter of `content/_index.md`. The layouts only lay it out, so a translation is one more `_index.<lang>.md`. |
| FAQ | `content/faq/_index.md` front matter: every question, in groups, laid out by `layouts/faq/list.html` (`/faq/#<id>` opens one). The home page shows those with `home: true` (`layouts/partials/faq.html`); keep it to three or four. |
| Get the app (`/get/`) | `content/get/_index.md` (the Android, iPhone and iPad, Web, and desktop cards' copy), laid out by `layouts/get/list.html`, two by two. The nav's "Get the app" opens it. |
| Store links, the App Store switch | `[params.stores]` in `hugo.toml` (see *The App Store switch* below). `desktop` is `/desktop/`. |
| Desktop app (`/desktop/`) | `content/desktop/_index.md` (the guide; its `##` headings make the sidebar), laid out by `layouts/desktop/list.html` (a download card per system, the visitor's first). The packages are Conveyor's, served beside it from `/var/www/freqdroid-desktop` (`../docs/desktop-release.md`, nginx's `/desktop/` locations); the page reads their version from `/desktop/metadata.properties`, starting from the newest `release-notes/` folder (`partials/desktop-version.html`, also the `desktop-version` shortcode). `[params.desktop]` in `hugo.toml`: `macLive` (the Mac's zips, or "coming soon") and `storeLive` (the Microsoft Store badge, or "on its way"). |
| Home page sections | `layouts/index.html` → `layouts/partials/*.html` |
| Styles | `assets/css/site.css` (minified and fingerprinted by Hugo) |
| Screenshots on the home, Features and Screenshots pages | `static/shots/*.webp` (see below) |
| A few other screenshots (Screenshots page, notification guides) | `static/images/`, a link to the repo's `images/` |
| What's new | `layouts/whats-new/list.html`, built from `../release-notes/v*/en-GB.txt` and the dates in `../CHANGELOG.md` (mounted in `hugo.toml`). Versions before `from` in `content/whats-new/_index.md` are left out. It uses the notification guides' `docs` sidebar for the versions, with a small script that highlights the one being read. |
| Features | `content/features/_index.md` front matter, laid out by `layouts/partials/features-page.html`: a section per subject, each with its screenshots (`layout`: `row`, `split` or `wide`, whose tablets are optional). `/navigation/`, once a page of its own, redirects here. |
| Backtest (`/backtest/`) | `content/backtest/_index.md` front matter, laid out by `layouts/backtest/list.html`: a section per subject (`layout`: `stage`, `split`, `versus` or `phones`), then the setup steps and notes. Its section on the home page is `backtest` in `content/_index.md` (`layouts/partials/backtest.html`). |
| Screenshots | `content/screenshots/_index.md` front matter, laid out by `layouts/partials/screenshots-page.html`: a section per device, and a full-size view in a `<dialog>`. `soon: true` shows "Coming soon" until `appStoreLive`. |
| The chips that jump to a page's sections | `layouts/partials/chip-nav.html` and `chip-nav-script.html` (Features and Screenshots) |
| Notification guides | `content/notifications/*.md` (they carry their own `#` heading; `weight` orders them and `linkTitle` names them in the sidebar), laid out by `layouts/notifications/` → `layouts/partials/docs-notifications.html` (sidebar with the guides and the page's `##` sections, previous/next links) |
| Web app page (hosted app, download, Docker, CORS) | `content/web/_index.md`, laid out by `layouts/web/list.html` (sidebar with the page's `##` sections, highlighted while read by `layouts/partials/section-nav-script.html`, and links to the app and downloads). The app itself isn't part of the Hugo site: `../scripts/deploy-web.sh` puts it at `/app/` and its zips at `/download/`, from folders beside the site's (`../docs/web-release.md`) |
| Custom bots (`/api/`: the calls and fields of FreqTrade's API the app uses) | `content/api/_index.md`, laid out by `layouts/api/list.html` like the Web app page. A call or field added to `FreqTradeApi` or its DTOs in `:core:remote` is added here too. |
| nginx site | `nginx/freqdroid.com.conf`, the copy of the server's; installed by hand |
| Support | `content/support/` |
| Privacy | `content/privacy/_index.md` (matches `../PRIVACY.md`), laid out by `layouts/privacy/list.html`: a sidebar with its `##` sections, as on the Web app page (the highlighting is `layouts/partials/section-nav-script.html`, shared by both) |
| Badges (Play, App Store, the web app, desktop), browser frame, icons | `layouts/partials/badges.html` (hero and call to action), `layouts/partials/browser.html`, `layouts/partials/icon.html` |
| Nav | `layouts/partials/nav.html`: every link is a page of its own (none jumps into the home page), and the current one is marked |

## Rules

- **Keep the copy true to the app.** A release that adds or changes a feature updates the
  matching feature row, FAQ answer or Features section, and retakes the screenshots it changes.
- **Privacy**: a change to what the app sends updates `content/privacy/_index.md` and
  `../PRIVACY.md` together (CLAUDE.md → Privacy).
- **Analytics**: cookieless Umami page counts (`layouts/partials/head.html`; /app/ from `../webApp/hosted/umami.html`, docs/web-release.md). Store clicks
  are `play-store-click` and `app-store-click`; links to the web app are `web-app-open`,
  `web-app-download` (the latest zip) and `web-app-versions` (`/download/`), and to the desktop
  app's download page `desktop-download`. Each carries `from`,
  where it was clicked: `hero`, `cta`, `home` (the web app section), `get`, `faq`, `footer`, and
  on the Web app page `card`, `sidebar` or `text`.

## The App Store switch

The iPhone and iPad app isn't on the App Store yet. Once Apple approves it and it's released, set

```toml
[params.stores]
  appStoreLive = true
```

in `hugo.toml` and push `main`. That one line puts the App Store badge (`app-store-click`) in the
hero, the call to action, `/get/` and the footer, drops "coming soon" there, and switches the copy
that has a `…Live` twin: `descriptionLive` in `hugo.toml`, the hero's `eyebrowLive` and `cta.textLive` in `content/_index.md`, and
`aLive` in `content/faq/_index.md`. `appStore` is the app's link (id 6834137929). The badge is
Apple's, from `tools.applemarketingtools.com`, as the Play badge comes from Google.

## Screenshots

The home page uses unframed screenshots in CSS frames: phone shots in a phone frame, as 720 px wide
WebP (the frame is 1080 × 2340; taller shots are cropped at the bottom), and the web app's in a
browser window (`layouts/partials/browser.html`, 16:10, cropped at the bottom) or a tablet frame.

- `bot-comparison`, `profit-over-time`, `performance`: from the real
  bots (`../images/*.png`, March 2026), with the status bar replaced by a clean 9:41 one.
- `settings`: the test bot (`testBot/run.sh`, docs/test-bot.md).
- `summary`, `summary-ratio`, `bot`, `fills`, `chart`, `chart-timeframes`, `chart-types`, `pairs`, `profit`, `cumulative`,
  `distribution`, `timing`, `long-short`, `adds-trims`, `trade`, `trade-details`, `widget`, `widget-large`:
  the demo bot (Add Bot → Try the demo bot) on a 1080 × 2340, 420 dpi emulator in dark theme, with SystemUI demo mode (9:41,
  full battery, wifi with `-e fully true`, or it has a "!"). The clock is moved in by 46 px, so the
  frame's round corner doesn't cut it. For the widget with open trades, force a few entries first:
  the demo bot keeps them until the app restarts.
- `iphone-*` (iPhone 18 Pro) and `ipad-*` (iPad Pro 13", landscape): the demo bot in the simulator, with the
  status bar from docs/app-store.md. Holding the app's icon turns it into a widget of any size.
- `tablet-*` and `duo-*`: the stores' own, resized from `fastlane/` (`tenInchScreenshots`, `duo-outer-*`); `tablet-workspace` is Play's first with one chart instead of two.

- `web-workspace` (hero), `web-two-charts` (the web app section, Features and the repo's README), `web-chart-two` (Features), `web-trade`, `web-tablet` (its tablet frame), `web-stats` (Features),
  `web-summary` (Screenshots): the
  web app (`./gradlew :webApp:wasmJsBrowserDevelopmentRun`) with the demo bot (Add Bot → Try the
  demo bot), dark theme, taken with Playwright's Chromium at 1280 × 800 (`web-tablet`: 1180 × 820)
  and a device pixel ratio of 2, no browser chrome; saved 1600 px wide (`web-tablet` 1400). With
  one bot the Bots tab opens its workspace, so there's no list-and-detail shot of Bots: don't fake
  a second bot for one.
- `backtest-*`: a FreqTrade 2026.11 webserver and a dry-run bot in Docker (set up as `testBot/run.sh` does, on
  Binance futures, 12 pairs, a 5000 USDT wallet), with example strategies written for the shots (`TrendRider`,
  `BandReversion`: never one that's really traded) over 2026's candles. The bot's trades are simulated too: a
  backtest's from November on, with a few left out and prices and times moved a little; the page's notes say so. The
  web app at 1280 × 800 as above; `backtest-trades` and `backtest-run` are the right pane alone, cropped
  from the same size and 1200 px wide. `backtest-phone-*`: the emulator, as the phone shots. A run
  shows its profit in the list once it has been opened.

To refresh a phone one: take it on the emulator in demo mode, then

```
python3 -c "from PIL import Image; im=Image.open('in.png').convert('RGB'); im.resize((720, round(im.height*720/im.width)), Image.LANCZOS).save('website/static/shots/name.webp', 'WEBP', quality=82, method=6)"
```

The emulator draws a pill at the top centre of its screenshots: paint it out with the
background colour, `(2, 6, 23)` in dark theme, over `(380, 20)`–`(700, 80)` at 1080 px wide.
