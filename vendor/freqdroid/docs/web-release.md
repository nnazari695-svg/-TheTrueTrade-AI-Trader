# Web release

The web app ships three ways, all from the same build:

| What | Where | Made by |
|---|---|---|
| Hosted copy | https://freqdroid.com/app/ | `scripts/deploy-web.sh` |
| Download (app + Docker files) | https://freqdroid.com/download/freqdroid-web-<versionName>.zip, and `freqdroid-web-latest.zip` | `./gradlew :webApp:webZip`, uploaded by the same script |
| Docker image | built by the user from the download (`docker compose up -d`) | `webApp/docker/` |

The user-facing instructions are the website's [Web app page](../website/content/web/_index.md)
(freqdroid.com/web) and the README inside the zip ([webApp/docker/README.md](../webApp/docker/README.md)).

## Build

```shell
./gradlew :webApp:webZip
```

This writes `webApp/build/release/freqdroid-web-<versionName>.zip`:

```
freqdroid-web-<versionName>/
  app/              the production build (wasmJsBrowserDistribution), without source maps
  Dockerfile        nginx-unprivileged serving app/ on port 8080
  compose.yaml      port 8081, and BOTS
  nginx/            the site config and the script that turns BOTS into proxy locations
  README.md
```

`@VERSION@` in `sw.js`, `README.md` and `compose.yaml` becomes the versionName, so each release's
service worker starts a fresh cache.

## Visit count (hosted copy only)

`scripts/deploy-web.sh` puts `webApp/hosted/umami.html` before `</head>` in the hosted copy's
`index.html`; the zip and Docker image never get it, so a self-run copy sends nothing. It loads
the freqdroid.com website's Umami script (`umami.codeskraps.com`, the same website id as
`website/layouts/partials/head.html`) unless the web app's Usage stats switch is off
(`freqdroid.setting.share_usage_stats` = `false` in localStorage). Visits show as the page
`/app/` in the freqdroid.com website's stats. The app itself sends no usage events on web.
The snippet sets `data-exclude-hash`: the address after `#` names the screen, with bot ids and
pairs (`RoutePath.kt`), and Umami records a page view on every `pushState` unless the address
it sees (hash left out) stays the same.

## The app as a PWA

`webApp/src/wasmJsMain/resources/` holds `index.html` (loading screen, manifest, service worker
registration), `manifest.webmanifest`, `sw.js` and `icons/` (from the Play icon). The service
worker serves the `.wasm` files (hash in the name) from its cache and everything else network
first, so the app opens offline and a new release shows on the next load. It skips other origins
and any path with `/api/` or `/bots/`, so bot traffic is never cached. Browsers only run it on
https:// or localhost, so a copy opened over http:// on a LAN works but can't be installed.

All paths are relative: the app runs at a site's root or in a subfolder (`/app/`).

## Docker image and the bot proxy

`BOTS="main=http://192.168.1.10:8080 spot=http://freqtrade:8080"` makes
`nginx/50-freqdroid-bots.sh` (run by the nginx image's entrypoint) write one
`location /bots/<name>/` per bot into `/tmp/freqdroid-bots/bots.conf`, proxying to that bot with
the websocket upgrade. The user adds the bot in FreqDroid as `http://<host>:8081/bots/<name>`:
same origin as the page, so no CORS and no mixed content. Only listed bots are reachable; names
are `[A-Za-z0-9_-]+` and URLs `http(s)://host[:port]` without a path, anything else is skipped
with a log line. The resolver is the container's (Docker DNS), so container names work and a
restarted bot's new IP is picked up.

To check it against the test bot ([test-bot.md](test-bot.md)):

```shell
cd "$(mktemp -d)" && unzip -q ~/AndroidStudioProjects/FreqDroid/webApp/build/release/freqdroid-web-*.zip && cd freqdroid-web-*
docker build -t freqdroid-web:test .
docker run -d --rm --name freqdroid-web-test -p 8091:8080 --add-host host.docker.internal:host-gateway \
    -e BOTS="test=http://host.docker.internal:8080" freqdroid-web:test
curl http://localhost:8091/bots/test/api/v1/ping     # {"status":"pong"}
```

Then add `http://localhost:8091/bots/test` with `testBot/run.sh creds` in the app at
http://localhost:8091.

There's no registry: users build the image from the download. Publishing one (Docker Hub, GHCR)
would be a `docker buildx build --platform linux/amd64,linux/arm64 --push` of the unzipped folder.

## Hosting on freqdroid.com

The Hugo site is built on the server by the Gogs hook, which has no Gradle, so the app is deployed
separately, next to it:

| Path | Folder on `me` |
|---|---|
| `/app/` | `/var/www/freqdroid-app/` |
| `/download/` | `/var/www/freqdroid-download/` (autoindex) |

The nginx site is [website/nginx/freqdroid.com.conf](../website/nginx/freqdroid.com.conf), the
copy of `/etc/nginx/sites-available/freqdroid.conf`. Change it in the repo first, then copy it to
the server, `nginx -t` and `systemctl reload nginx`.

`scripts/deploy-web.sh` builds the zip, uploads the `.wasm` files first and then the rest of `app/`
(so the new `freqdroid.js` never points at a missing file), keeps the previous release's `.wasm`
files for a week, uploads the zip and copies it to `freqdroid-web-latest.zip`, then checks both
URLs. Run it from `main` after the release tag (`HOST=` picks another ssh host).

Things the hosted copy can't do, which the Web app page explains: reach `http://` bots (mixed
content; Add Bot warns on the web when the page is https:// and the URL http://), or reach a bot
that doesn't list `https://freqdroid.com` in `CORS_origins`.
