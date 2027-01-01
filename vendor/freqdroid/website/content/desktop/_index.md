---
title: "FreqDroid for desktop"
linkTitle: "Desktop"
description: "The FreqDroid desktop app for Windows, macOS and Linux: download it, install it, and keep it up to date."
lead: "The same app as on your phone, in a window of its own: every bot on one dashboard, your strategy's charts, and your bots' alerts from the tray, even with the window closed. It reaches your bots as the phone does, so there's no CORS to set up, and http:// on your own network works too."
# Laid out by layouts/desktop/list.html: the download cards come from there, the guide below is
# this file. The ## headings make the sidebar's "On this page". Switches (Mac, Microsoft Store) are
# [params.desktop] in hugo.toml. {v} in data-version-code is filled with the deployed version.
---

## What you get

- **Every bot in one window**: the Bots, Pairs and Stats tabs, and a bot's workspace with its summary, one or two charts and its trades side by side, as on a tablet.
- **Alerts from your bots**: closed trades, locks, a bot that stops answering. They come straight from each bot's websocket, with nothing to set up, as your system's notifications.
- **The tray**: close the window and FreqDroid keeps listening. The tray menu shows today's profit, the open trades and each bot's state, and pauses alerts for an hour or until tomorrow.
- **Passwords behind your keychain**: encrypted with a key kept in Windows Credential Manager, the macOS Keychain or the Secret Service on Linux.
- **No CORS, no proxy**: unlike the [web app](/web/), the desktop app talks to your bot directly, wherever it runs.

## Windows

**From the Microsoft Store** (recommended): install FreqDroid from its Store listing. The Store keeps it up to date, and Windows trusts it from the first launch.

**The portable .zip**, if you'd rather not use the Store: unzip it anywhere and run `bin\FreqDroid.exe`. It installs nothing and doesn't update itself: download the new zip when there's a new version. The zip isn't signed, so the first time Windows SmartScreen says it "protected your PC": click **More info → Run anyway**.

Don't install both: the Store's copy and the zip keep their bots and settings in the same folder, so pick one.

## macOS

Download the zip for your Mac (**Apple silicon** for M1 and newer, **Intel** for older Macs), open it and drag **FreqDroid** to **Applications**. It updates itself: when a new version is out, it asks to install it.

The Mac app is signed with a Developer ID. Apple's check of it (notarization) is still under way, so it isn't offered yet; until then, FreqDroid runs in your browser at [freqdroid.com/app](/app/).

## Linux

**Debian, Ubuntu, Mint and other apt systems**: install the `.deb`. It adds FreqDroid's apt repository, so updates come with your system's own. From a terminal:

<pre><code data-version-code="wget https://freqdroid.com/desktop/debian/carles-sentis-freqdroid_{v}_amd64.deb
sudo apt install ./carles-sentis-freqdroid_{v}_amd64.deb">wget https://freqdroid.com/desktop/debian/carles-sentis-freqdroid_{{< desktop-version >}}_amd64.deb
sudo apt install ./carles-sentis-freqdroid_{{< desktop-version >}}_amd64.deb</code></pre>

Then start **FreqDroid** from your applications, or run `freqdroid`.

**Any other distribution**: unpack the `.tar.gz` and run `bin/freqdroid` inside it. The tarball doesn't update itself.

**The tray on GNOME** needs the AppIndicator extension (Ubuntu has it already). Without a tray, closing the window quits FreqDroid, and alerts show as pop-ups in the window while it's open; Settings → Alerts says so.

## Updates

| | How it updates |
|---|---|
| Microsoft Store | The Store, in the background |
| Windows .zip | By hand: download the new zip |
| macOS | Itself: it asks when a new version is out |
| Linux .deb | apt, with your system's updates |
| Linux .tar.gz | By hand: download the new tarball |

[What's new](/whats-new/) lists every version's changes.

## Your data

Your bots, settings and cached trades are kept in a folder only your user account can read, and the passwords beside them, encrypted with a key in your system's keychain:

| | Folder |
|---|---|
| Windows | `%APPDATA%\FreqDroid` |
| macOS | `~/Library/Application Support/FreqDroid` |
| Linux | `~/.local/share/freqdroid` |

FreqDroid sends anonymous usage stats (which you can turn off in Settings → Privacy) and crash reports to the developer's own servers, never your bots, logins or trades. The [privacy policy](/privacy/#the-desktop-app) has the details.

## Uninstall

- **Windows**: Settings → Apps → FreqDroid → Uninstall (the zip: delete its folder).
- **macOS**: quit FreqDroid and move it from Applications to the Bin.
- **Linux**: `sudo apt remove carles-sentis-freqdroid` (the tarball: delete its folder).

To remove your bots and settings too, delete the folder above and the "FreqDroid" entry in your system's keychain.

## Problems?

- **It can't reach my bot**: check the URL from the computer's browser first (`http://<bot>:8080/api/v1/ping` should answer `{"status":"pong"}`). FreqTrade's `listen_ip_address` must not be `127.0.0.1` if the bot runs on another machine.
- **No notifications**: allow FreqDroid in your system's notification settings, and check Settings → Alerts in the app.
- **Anything else**: see [Support](/support/), or the [FAQ](/faq/).
