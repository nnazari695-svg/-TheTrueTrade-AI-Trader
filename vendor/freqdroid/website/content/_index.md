---
title: "FreqDroid — FreqTrade on your phone, your computer and in your browser"
# The home page's copy. The layouts only lay it out, so a translation is one more file
# (_index.es.md …). Keep it true to the app: a release that changes a feature updates its row
# here, or its FAQ answer in content/faq/_index.md (website/README.md).

hero:
  # eyebrowLive and cta.textLive replace these once hugo.toml's appStoreLive is true.
  eyebrow: "Android · Mac · Windows · Linux · Web · iPhone soon"
  eyebrowLive: "Android · iPhone · iPad · Mac · Windows · Linux · Web"
  title: "Your <span class=\"nowrap\">FreqTrade bots,</span>"
  titleAccent: "in your pocket."
  subtitle: "Every bot on one dashboard, your strategy's charts, force entries and exits, and trade alerts the moment they fill. On your phone, on your computer, or in a browser tab."
  highlights:
    - icon: "server"
      text: "Talks only to your bots"
    - icon: "key"
      text: "Passwords encrypted on the device"
    - icon: "user"
      text: "No account, no ads, no tracking"
    - icon: "code"
      text: "Free and open source"

features:
  - id: "dashboard"
    kicker: "Dashboard"
    title: "Every bot on one screen"
    text: "Add as many bots as you run, on any server, and see how they're doing side by side, with totals across all of them."
    image: "/shots/profit-over-time.webp"
    alt: "Stats, Profit: daily profit bars and a trade count line"
    points:
      - "Open and closed trades from every enabled bot in one list"
      - "Profit over time, cumulative profit and profit distribution"
      - "Totals kept per stake currency, never USDT added to BTC"
      - "Give each bot a colour, and spot it in Pairs, Stats and notifications"
  - id: "per-bot"
    kicker: "Per bot"
    title: "Drill into any bot"
    text: "Open one bot for what FreqUI shows on a desktop: its stats, trades, pairs and logs."
    image: "/shots/summary.webp"
    alt: "Stats, Summary for one bot: closed profit, drawdown, trades and ratios on cards"
    points:
      - "A Summary you can read at a glance: profit factor, CAGR, Sharpe, Sortino and more on a scale from losing to good, each explained with a tap"
      - "Any period, from a month to all time or days you pick, compared with the stretch before it"
      - "Streaks, exit efficiency, profit by hour, weekday and time held, a profit calendar, and the bot against holding the coins it traded"
      - "Trade log, pair performance, entries and exits, balance and wallet history"
      - "Open trades with the live rate and how far price is from the stoploss"
      - "Sort positions, orders, fills and closed trades; filter fills and closed trades by pair, side, exit reason or entry tag"
      - "Live updates over the bot's websocket: a trade opening or closing shows within a second"
  - id: "charts"
    kicker: "Charts"
    title: "Your strategy's chart"
    text: "Candles with your strategy's indicators, and your trades drawn on them. It refreshes on its own."
    image: "/shots/chart-types.webp"
    alt: "Chart type sheet over a chart: candles, hollow candles, Heikin-Ashi, bars, line, area and a log scale"
    points:
      - "Your strategy's indicators, on the main chart or a subplot, kept per bot and saved as templates"
      - "Candles, hollow candles, Heikin-Ashi, bars, line or area, on a linear or log scale"
      - "Buys and sells at their fill price; entry, stoploss and liquidation lines on the open trade"
      - "Your strategy's entry and exit signals on the candles they fire on"
      - "Other timeframes and the bot's other pairs, one tap away, or in a second chart on a wide window"
  - id: "control"
    kicker: "Control"
    title: "Trade from your phone"
    text: "Step in when the strategy can't, without opening a laptop."
    image: "/shots/trade.webp"
    alt: "Exit form: amount slider with quick picks, market or limit"
    points:
      - "Force an entry or exit, market or limit, partial exits included"
      - "Cancel a stuck order, reload or delete a trade"
      - "Start, stop or reload the bot; manage the blacklist and pair locks"
  - id: "widgets"
    kicker: "Widgets"
    title: "On your home screen"
    text: "See how your bots are doing without opening the app, on Android, iPhone and iPad."
    image: "/shots/widget-large.webp"
    alt: "Home screen with a FreqDroid widget: open profit, today's profit, a 30-day chart and four open trades"
    points:
      - "Open profit, today's profit and balance, for one bot or all of them"
      - "Make it larger for a profit chart, then your open trades or a row per bot"
      - "Follows the app's theme, and says when a bot is offline"

backtest:
  kicker: "Backtest"
  title: "Is your bot keeping up with its backtest?"
  text: "Add a FreqTrade server in webserver mode and run, read and compare backtests with the charts you already know."
  image: "/shots/backtest-bot.webp"
  alt: "Compare: a backtest and a bot on one growth chart, with their profit, drawdown and ratios in two columns"
  points:
    - icon: "panes"
      title: "Backtest this bot"
      text: "One tap fills in your bot's setup, from the day it started. Then see which trades match, and where they differ."
    - icon: "chart"
      title: "See every trade"
      text: "Each one on its pair's candles, with the indicators of the strategy that ran, and any other timeframe or pair in a second chart."
    - icon: "sliders"
      title: "Pick the better version"
      text: "Up to four runs side by side, with the best figures marked and the settings that differ."

notifications:
  title: "Never miss a trade"
  text: "Your bot's webhooks reach your phone the moment a trade opens or closes. Run your own ntfy server, or use FreqDroid's push relay with nothing to host."
  points:
    - "ntfy: your server, your topics, streamed live (Android) or checked on a schedule"
    - "Push relay, on Android and iPhone: register in the app and paste one URL into your bot's webhook config"
    - "Tap an alert to open its trade; liquidation warnings get their own high-importance channel on Android"
    - "Filter the list by event type: entries, exits, protections, strategy messages and more"
    - "On a computer there's nothing to set up: the desktop app and the web app hear your bots over their own websockets, and the desktop app keeps listening from the tray"

howItWorks:
  title: "Connect a bot in three steps"
  text: "FreqDroid talks straight to your bot's REST API, the same one FreqUI uses. There's no FreqDroid server in between."
  steps:
    - title: "Turn on the API"
      text: "Enable <code>api_server</code> in your bot's config, with a username and password."
    - title: "Make it reachable"
      text: "Your phone or computer needs to reach the API: on your home network, over a VPN such as WireGuard or Tailscale, or behind a reverse proxy with HTTPS."
    - title: "Add the bot"
      text: "Enter its URL, username and password in FreqDroid. Repeat for every bot you run."

security:
  title: "Private and secure by default"
  points:
    - title: "Encrypted on the device"
      text: "Bot passwords are encrypted with the Android Keystore (iPhone: the Keychain, on that device only; a computer: a key in the system's keychain), never stored in the database, and left out of backups."
    - title: "Careful with your login"
      text: "FreqTrade's token sign-in instead of your password on every request, and a question first before a bot is added over plain http:// to a public address."
    - title: "App lock, hidden amounts"
      text: "A PIN of FreqDroid's own to open it, with Face ID or a fingerprint as a shortcut, and an eye that hides every amount while someone's looking."
    - title: "No tracking"
      text: "No account and no ads. Anonymous usage stats you can turn off, and crash reports, never include your bots or trades: your trading data never reaches FreqDroid's developers."


web:
  kicker: "Web · Desktop · Big screens"
  title: "In your browser, or on your computer"
  text: "The same app in a browser tab, or as a desktop app for macOS, Windows and Linux, made for a wide window. Nothing sits between it and your bots."
  image: "/shots/web-two-charts.webp"
  alt: "The web app in a browser: a bot's summary, AVAX/USDT on two charts, 1h and 4h, and its open positions"
  url: "freqdroid.com/app"
  layouts:
    - icon: "rail"
      title: "A navigation rail"
      text: "From 600 dp wide, on a tablet, a phone in landscape or a window on your computer, the tabs and Settings sit in a rail on the left, beside every screen."
    - icon: "panes"
      title: "Two panes"
      text: "Bots, pairs, trades, notifications and settings open what you pick beside the list, so you never lose your place. Bots and Pairs always have one open, starting with the first."
    - icon: "chart"
      title: "A bot workspace"
      text: "Like FreqUI's Trade page: the bot's summary, a chart and its trades at once, and a trade opens on the right. Put a second chart beside or below the first to see another timeframe, linked by time."
    - icon: "chart"
      title: "Every stat at once"
      text: "Stats is a grid: key figures, profit, equity, balance, timing and more for all your bots or one, over everything or the last few months. Tap a card to see it full size."
  tablet:
    image: "/shots/web-tablet.webp"
    alt: "Pairs on a tablet-sized window: the rail, the pair list and the BTC/USDT chart beside it"
  ways:
    - title: "Try it now"
      text: "Open the web app and tap \"Try the demo bot\": a simulated bot in the page, every screen working, nothing sent anywhere."
      link: "/app/"
      linkText: "Open the web app"
      event: "web-app-open"
    - title: "Run it yourself"
      text: "Download the app with its Dockerfile and run it on your own network: it can proxy bots that are only reachable over http://."
      link: "/download/freqdroid-web-latest.zip"
      linkText: "Download for Docker"
      event: "web-app-download"
      more: "/web/"
      moreText: "How it works"
    - title: "Install it on your computer"
      text: "The desktop app for macOS, Windows and Linux: no CORS to set up, passwords behind the system's keychain, and alerts from the tray with the window closed. It updates itself."
      link: "/desktop/"
      linkText: "Download for desktop"
      event: "desktop-download"

cta:
  title: "Take your bots with you"
  text: "Free on Google Play, for Mac, Windows and Linux, and in your browser, with iPhone and iPad on their way. No account needed."
  textLive: "Free on Google Play, the App Store, for Mac, Windows and Linux, and in your browser. No account needed."
---
