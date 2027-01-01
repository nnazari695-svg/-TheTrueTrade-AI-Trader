---
title: "Get FreqDroid"
lead: "Free on every platform, with no account and no ads. Pick where you'd like to watch your bots."
# The cards are laid out by layouts/get/list.html, two by two: phones above, computers below.
# Store links and the App Store switch are [params.stores] in hugo.toml; the desktop page is content/desktop/.
android:
  title: "Android"
  text: "Phones, tablets and foldables, with home-screen widgets and push notifications."
  points:
    - "Android 7.0 or newer"
    - "Navigation rail and two panes on a tablet"
    - "Alerts through your ntfy server or the push relay"
web:
  title: "Web"
  text: "The same app in a browser tab. Try it with the demo bot, or run it on your own network with Docker."
  points:
    - "Chrome or Edge 119+, Firefox 120+, Safari 18.2+"
    - "Installs as an app and opens offline"
    - "Your bot needs https:// and a CORS setting, or the Docker proxy"
iphone:
  title: "iPhone and iPad"
  text: "The same app, built from one codebase, with notifications from your ntfy server or the push relay."
  points:
    - "iOS and iPadOS 18.2 or newer"
    - "On iPad and the opened iPhone Duo, lists beside their details and the bot workspace"
    - "Passwords in the Keychain, on that device only"
    - "Native tab bar and navigation"
desktop:
  title: "Mac, Windows and Linux"
  text: "The same app in a window of its own, with your bots' alerts from the tray. It reaches your bot as the phone does, so there's no CORS to set up."
  points:
    - "macOS on Apple silicon or Intel, Windows 10 or 11, Linux on x64 (.deb or a tarball)"
    - "Passwords encrypted with a key in the system's keychain"
    - "Alerts from your bots' websockets, and today's profit in the tray menu"
    - "Updates itself on Mac and Windows; on Linux, apt updates the .deb"
---
