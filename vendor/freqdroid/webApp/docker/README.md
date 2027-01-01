# FreqDroid for the web, @VERSION@

FreqDroid in your browser: the same app as on Android and iPhone, served from your own machine.
It needs a browser with WebAssembly GC: Chrome or Edge 119+, Firefox 120+, Safari 18.2+.
More at https://freqdroid.com/web/.

## With Docker

```
docker compose up -d
```

Then open `http://<this machine>:8081`. To build and run it without Compose:

```
docker build -t freqdroid-web:@VERSION@ .
docker run -d --name freqdroid-web -p 8081:8080 freqdroid-web:@VERSION@
```

### Reaching your bots

Two ways:

- **Through this container (simplest).** List your bots in `BOTS` in `compose.yaml` (or
  `docker run -e BOTS=...`), each as `name=URL`, separated by spaces:

  ```
  BOTS: "main=http://192.168.1.10:8080 spot=http://freqtrade:8080"
  ```

  In FreqDroid, add each bot with the URL `http://<this machine>:8081/bots/<name>`, for example
  `http://192.168.1.20:8081/bots/main`, and its usual username and password. The browser talks
  only to this container, so FreqTrade needs no CORS setting. A bot in another Compose project
  is reachable by its container name once both are on the same Docker network.
- **Directly.** Add the bot with its own URL. FreqTrade must then allow this page's address:
  in its config, `"api_server": { ..., "CORS_origins": ["http://192.168.1.20:8081"] }`.

## Without Docker

`app/` is the whole app: static files that any web server can serve (nginx, Caddy, Apache,
`python3 -m http.server`). The server must send `.wasm` files as `application/wasm`. Bots are
then reached directly, so they need the CORS setting above.

## Install it as an app

Served over https:// or from localhost, Chrome and Edge offer **Install FreqDroid** in the address
bar, and Safari has **Add to Dock** / **Add to Home Screen**: it then opens in its own window and
starts without a network (the demo bot works offline). Over plain http:// on your network it
works the same in a tab, but browsers don't offer to install it.

## Your data

Bots and settings stay in this browser's storage for the site, with passwords encrypted by a key
the browser won't export. Nothing is sent anywhere but to your bots.
