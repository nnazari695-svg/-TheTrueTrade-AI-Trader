// FreqDroid web app's service worker: makes the app installable and lets it open offline (the
// demo bot works without a network). It only caches the app's own files, never a bot's API:
// those requests go to another origin, or through the Docker image's /bots/ proxy, which it skips.
// The build replaces @VERSION@, so each release starts a fresh cache and drops the last one's.
const CACHE = "freqdroid-@VERSION@";
const SHELL = ["./", "index.html", "freqdroid.js", "manifest.webmanifest", "icons/icon-192.png"];

self.addEventListener("install", (event) => {
  event.waitUntil(caches.open(CACHE).then((cache) => cache.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((k) => k.startsWith("freqdroid-") && k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  if (request.method !== "GET") return;
  const url = new URL(request.url);
  if (url.origin !== self.location.origin) return;
  if (url.pathname.includes("/api/") || url.pathname.includes("/bots/")) return;

  // The .wasm files have a content hash in their name: once cached, they never change.
  if (url.pathname.endsWith(".wasm")) {
    event.respondWith(
      caches.match(request).then((hit) => hit || fetch(request).then((response) => keep(request, response)))
    );
    return;
  }
  // Everything else: the network first, so a new release shows at once; the cache when offline.
  event.respondWith(
    fetch(request)
      .then((response) => keep(request, response))
      .catch(() => caches.match(request).then((hit) => hit || Promise.reject(new Error("offline"))))
  );
});

function keep(request, response) {
  if (response.ok && response.type === "basic") {
    const copy = response.clone();
    caches.open(CACHE).then((cache) => cache.put(request, copy));
  }
  return response;
}
