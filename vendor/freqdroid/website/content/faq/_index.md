---
title: "Questions, answered"
lead: "About FreqDroid, your bots, notifications and your data. Something missing? Ask on the support page."
# Every question, in groups (layouts/faq/list.html). "home: true" also puts one on the home
# page (layouts/partials/faq.html), in this order: keep it to three or four. "id" is the
# question's anchor (/faq/#cost); keep it once a link may point at it. Keep the answers true to
# the app (website/README.md). "aLive" replaces "a" once hugo.toml's appStoreLive is true.
groups:
  - title: "About FreqDroid"
    questions:
      - id: "cost"
        home: true
        q: "What does FreqDroid cost?"
        a: "Nothing. No ads, no subscription and no in-app purchases. The source code is open under the MIT License."
      - id: "try"
        home: true
        q: "Can I try it without a FreqTrade bot?"
        a: "Yes. On the Add Bot screen, tap \"Try the demo bot\": a simulated bot that runs inside the app, with made-up prices and trades and every screen and action working. Nothing is sent anywhere, and you delete it from Bots when you're done. The quickest way is the <a href=\"/app/\" data-umami-event=\"web-app-open\" data-umami-event-from=\"faq\">web app</a>: nothing to install."
      - id: "freqtrade-team"
        q: "Is FreqDroid made by the FreqTrade team?"
        a: "No. FreqDroid is an independent app by codeskraps and isn't affiliated with the FreqTrade project."
  - title: "Platforms"
    questions:
      - id: "web"
        home: true
        q: "Is there a desktop or web version?"
        a: "Both. The <a href=\"/desktop/\" data-umami-event=\"desktop-download\" data-umami-event-from=\"faq\">desktop app</a> for macOS, Windows and Linux runs in a window of its own and reaches your bot as the phone does, over http:// on your network too, with no CORS setting. It keeps passwords behind the system's keychain, shows your bots' alerts from the tray with the window closed, and updates itself. The <a href=\"/web/\">web app</a> is the same app in a browser tab: try it on freqdroid.com with the demo bot or your own (it has to be on https://), or run it on your own network with Docker. It installs as an app, and shows alerts while it's open."
      - id: "big-screens"
        q: "Does it work on a tablet or a big screen?"
        a: "Yes. From 600 dp wide, on a tablet, a phone in landscape or a browser window, the tabs move into a rail on the left. With more room, a list and what you open from it sit side by side, and a bot's screen becomes a workspace like FreqUI's Trade page: its summary, a chart and its trades at once, with a trade opening on the right. A chart can have a second one beside or below it, on another timeframe or pair, that moves along with it."
      - id: "iphone"
        q: "Is there an iPhone or iPad app?"
        a: "Yes, it's on its way to the App Store: the same app, built from one codebase. On iPad and the opened iPhone Duo, as on an Android tablet, lists sit beside their details and a bot's screen is the workspace with its summary, a chart and its trades. On iPhone and iPad, notifications come from your own ntfy server or, encrypted, through the push relay."
        aLive: "Yes, <a href=\"/get/\">on the App Store</a>: the same app, built from one codebase. On iPad and the opened iPhone Duo, as on an Android tablet, lists sit beside their details and a bot's screen is the workspace with its summary, a chart and its trades. On iPhone and iPad, notifications come from your own ntfy server or, encrypted, through the push relay."
  - title: "Your bots"
    questions:
      - id: "internet"
        q: "Does my bot have to be on the internet?"
        a: "Your phone or computer has to reach the bot's API. A VPN such as WireGuard or Tailscale keeps the bot off the public internet; if you do expose it, put it behind HTTPS. The web app on freqdroid.com needs https:// and a CORS setting; <a href=\"/web/\">run it yourself</a> to reach a bot on your home network over http://."
      - id: "versions"
        q: "Which FreqTrade versions work?"
        a: "Current releases. Screens adapt to each bot's API version, and a feature that needs a newer bot says so: wallet history, for example, needs FreqTrade 2026.4 or newer."
      - id: "backtest"
        q: "Can I run backtests?"
        a: "Yes, on your own FreqTrade server in webserver mode. Add it like a bot and a Backtest tab appears, where you open saved backtests, run new ones, download candles, and compare runs with each other or with a bot's trades. <a href=\"/backtest/\">The Backtest page</a> shows it, and how to set it up."
      - id: "custom-bot"
        q: "Does it work with a custom bot?"
        a: "Yes, if it answers FreqTrade's REST API: a FreqTrade fork, or a bot of your own with the same calls. A handful are enough to see its trades and profit, and each one you add fills in more of the app. <a href=\"/api/\">The API page</a> lists them. FreqDroid is tested with FreqTrade, so other bots are best effort."
      - id: "notifications"
        q: "How do notifications work?"
        a: "Your bot sends webhooks either to your own ntfy server or to FreqDroid's push relay, which encrypts each one for your phone before it goes through Firebase (Android) or Apple's push service (iPhone). The <a href=\"/notifications/\">notification guides</a> have the config for both. On a computer there's nothing to set up: the desktop app and the web app hear your bots over the websocket they already use for live updates, and the desktop app keeps listening from the tray."
  - title: "Privacy"
    questions:
      - id: "data"
        home: true
        q: "Does my data go through FreqDroid's servers?"
        a: "No. The app talks straight to your bots. The optional push relay (push.freqdroid.com) only passes on notifications encrypted for your phone, and the developer's servers otherwise get only anonymous usage stats (which you can turn off) and crash reports, never your bots or trades. The <a href=\"/privacy/\">privacy policy</a> lists everything the app sends."
---
