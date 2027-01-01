---
title: "FreqDroid in your browser"
lead: "The same app as on your phone, in a browser tab: try it here with the demo bot, connect your own bot, or run it on your own network with Docker."
---

<div class="support-grid">
  <a class="support-card" href="/app/" data-umami-event="web-app-open" data-umami-event-from="card"><strong>Open the web app</strong><span>Runs here on freqdroid.com. Tap "Try the demo bot", or add your own.</span></a>
  <a class="support-card" href="/download/freqdroid-web-latest.zip" data-umami-event="web-app-download" data-umami-event-from="card"><strong>Download</strong><span>The web app with its Dockerfile, to run on your own machine.</span></a>
</div>

It needs a recent browser: Chrome or Edge 119 or later, Firefox 120 or later, or Safari 18.2 or
later. The first load downloads about 5 MB. Earlier versions of the download are in
<a href="/download/" data-umami-event="web-app-versions" data-umami-event-from="text">/download/</a>.

## Try it here

Open the [web app](/app/) and tap **Try the demo bot**: a simulated bot runs inside the page, with
made-up prices and trades, so you can try every screen without a bot of your own. Nothing is sent
anywhere.

## Connect your own bot

Add your bot with its URL, username and password, as in the app. Because this page is a website,
your browser sets two rules the phone and desktop apps don't have:

- **Your bot must use `https://`.** A page opened over https:// can't reach an http:// address.
  Put the bot behind a reverse proxy with a certificate (Caddy, nginx, Traefik), or run the web
  app on your own network (below).
- **Your bot must allow this page.** In the bot's config, add this line to `api_server`, next to
  `"enabled": true`, and restart the bot:

```json
"CORS_origins": ["https://freqdroid.com"],
```

Your bots, logins and settings stay in this browser, with passwords encrypted by a key the
browser won't hand out. The page talks straight to your bot: nothing goes through freqdroid.com.

## Run it on your own network

The download is the whole app, plus what Docker needs to serve it. It suits a bot on your home
network that's only reachable over http://.

```sh
curl -LO https://freqdroid.com/download/freqdroid-web-latest.zip
unzip freqdroid-web-latest.zip
cd freqdroid-web-*
docker compose up -d
```

Then open `http://<that machine>:8081`. To reach your bots without changing their config, list
them in `BOTS` in `compose.yaml`, as `name=URL` separated by spaces:

```yaml
environment:
  BOTS: "main=http://192.168.1.10:8080 spot=http://freqtrade:8080"
```

and add each one in FreqDroid with the URL `http://<that machine>:8081/bots/<name>`, for example
`http://192.168.1.20:8081/bots/main`. The browser then only talks to the container, which passes
the requests on to that bot (and only the bots you listed), so the bot needs no CORS setting. A
bot running in Docker on the same machine is reachable by its container name once both are on the
same Docker network.

Without `BOTS`, add bots by their own URL, and allow the page in their config as above, with the
address you open it at (for example `"CORS_origins": ["http://192.168.1.20:8081"]`).

No Docker? The `app` folder is plain static files: any web server can serve it, as long as it
sends `.wasm` files as `application/wasm`. The README in the download has the details.

## Install it as an app

Opened from freqdroid.com, from `localhost` or from any https:// address, the browser can install
FreqDroid as an app: **Install FreqDroid** in Chrome's or Edge's address bar, or **Add to Dock**
(Mac) and **Add to Home Screen** (iPhone, iPad) in Safari's share menu. It then opens in its own
window, and starts even without a network.

## What the web app doesn't do

- **Alerts with the page closed.** While it's open, the web app shows your bots' alerts (Settings →
  Alerts), as your browser's notifications too if you allow them. Closed, it hears nothing: for
  alerts at any time use the
  [Android app](https://play.google.com/store/apps/details?id=com.codeskraps.freqdroid), or the
  [desktop app](/desktop/), which keeps listening from the tray.
- **Home-screen widgets** are in the Android and iPhone apps only.
- **Trade history between visits.** Trades and stats are fetched again each time you open it.
