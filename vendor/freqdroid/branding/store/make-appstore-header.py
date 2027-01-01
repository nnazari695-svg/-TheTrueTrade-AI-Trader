#!/usr/bin/env python3
"""App Store product page header and search results art, one 5244x2950 PNG used for both.

No text, so it needs no translation: three iPhone screenshots from fastlane/screenshots/ios/en-GB
(Open Trades, the Chart, the Balance) on the app's near-black navy, with a glow in the icon's
teal-blue and the app's cyan accent. Re-run after new screenshots (from Public Pool's
make-appstore-header.py):

    python3 branding/store/make-appstore-header.py

Needs rsvg-convert (Homebrew librsvg) and sips. Writes branding/store/appstore-header.png with
no alpha channel (App Store Connect refuses one). Upload it by hand: App Store Connect → the app →
Distribution → the version → Header and Search Results.
"""
import base64, os, subprocess, tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SHOTS = os.path.join(ROOT, "fastlane/screenshots/ios/en-GB")
OUT = os.path.join(ROOT, "branding/store/appstore-header.png")
W, H = 5244, 2950


def embed(name, width, tmp):
    """The screenshot scaled to the size it's drawn at, as a JPEG data URI."""
    jpg = os.path.join(tmp, name + ".jpg")
    subprocess.run(["sips", "-s", "format", "jpeg", "-s", "formatOptions", "92", "--resampleWidth",
                    str(width), os.path.join(SHOTS, name + ".png"), "--out", jpg],
                   check=True, capture_output=True)
    return "data:image/jpeg;base64," + base64.b64encode(open(jpg, "rb").read()).decode()


def phone(href, x, y, w, angle):
    h = round(w * 2868 / 1320)
    r = round(w * 0.137)
    cx, cy = w / 2, h / 2
    return f"""
  <g transform="translate({x} {y}) rotate({angle} {cx} {cy})" filter="url(#shadow)">
    <clipPath id="c{x}"><rect width="{w}" height="{h}" rx="{r}"/></clipPath>
    <image width="{w}" height="{h}" clip-path="url(#c{x})" href="{href}"/>
    <rect width="{w}" height="{h}" rx="{r}" fill="none" stroke="#0a0f17" stroke-width="{round(w * 0.022)}"/>
  </g>"""


with tempfile.TemporaryDirectory() as tmp:
    side, centre = 1100, 1200
    svg = f"""<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}">
  <defs>
    <radialGradient id="bg" cx="50%" cy="45%" r="75%">
      <stop offset="0" stop-color="#1b2a44"/><stop offset="0.55" stop-color="#0b1222"/><stop offset="1" stop-color="#03060d"/>
    </radialGradient>
    <radialGradient id="indigo" cx="30%" cy="70%" r="45%">
      <stop offset="0" stop-color="#006c88" stop-opacity="0.35"/><stop offset="1" stop-color="#006c88" stop-opacity="0"/>
    </radialGradient>
    <radialGradient id="teal" cx="72%" cy="28%" r="40%">
      <stop offset="0" stop-color="#22d3ee" stop-opacity="0.18"/><stop offset="1" stop-color="#22d3ee" stop-opacity="0"/>
    </radialGradient>
    <filter id="shadow" x="-20%" y="-20%" width="140%" height="140%">
      <feDropShadow dx="0" dy="40" stdDeviation="60" flood-color="#000" flood-opacity="0.6"/>
    </filter>
  </defs>
  <rect width="{W}" height="{H}" fill="url(#bg)"/>
  <rect width="{W}" height="{H}" fill="url(#indigo)"/>
  <rect width="{W}" height="{H}" fill="url(#teal)"/>
  {phone(embed("iphone69-1-open-trades", side, tmp), 1150, 400, side, -6)}
  {phone(embed("iphone69-4-balance", side, tmp), 2994, 400, side, 6)}
  {phone(embed("iphone69-2-chart", centre, tmp), 2022, 172, centre, 0)}
</svg>"""
    src = os.path.join(tmp, "header.svg")
    open(src, "w").write(svg)
    png, jpg = os.path.join(tmp, "header.png"), os.path.join(tmp, "header.jpg")
    subprocess.run(["rsvg-convert", "-w", str(W), "-h", str(H), src, "-o", png], check=True)
    # Through JPEG and back drops the alpha channel
    subprocess.run(["sips", "-s", "format", "jpeg", "-s", "formatOptions", "95", png, "--out", jpg], check=True, capture_output=True)
    subprocess.run(["sips", "-s", "format", "png", jpg, "--out", OUT], check=True, capture_output=True)
print("wrote", OUT)
