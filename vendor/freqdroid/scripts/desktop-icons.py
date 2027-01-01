#!/usr/bin/env python3
"""The desktop app's icons, as squircles, from the iPhone icon.

Run from the repo root: python3 scripts/desktop-icons.py
Writes desktopApp/icons/{macos.icns,windows.ico,linux.png} (jpackage), desktopApp/icons/{mac,other}/
icon-<size>.png (Conveyor), and the window icon
desktopApp/src/desktopMain/resources/icon.png. Needs Pillow, and iconutil (macOS) for the .icns.
"""
import os
import shutil
import subprocess
import tempfile

from PIL import Image

SRC = "iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/freqdroid_ios.png"
# A superellipse |x|^n + |y|^n = 1: n = 5 is close to Apple's continuous-corner squircle.
N = 5.0
SUPERSAMPLE = 4


def squircle_mask(size):
    big = size * SUPERSAMPLE
    r = big / 2.0
    mask = Image.new("L", (big, big), 0)
    px = mask.load()
    for y in range(big):
        dy = abs((y + 0.5 - r) / r) ** N
        if dy >= 1:
            continue
        # The half-width of this row, so each row is one span instead of a test per pixel.
        half = r * (1 - dy) ** (1 / N)
        for x in range(int(r - half), min(big, int(r + half) + 1)):
            px[x, y] = 255
    return mask.resize((size, size), Image.LANCZOS)


def icon(canvas, art):
    """The artwork as a squircle of `art` pixels, centred on a transparent `canvas`."""
    tile = Image.open(SRC).convert("RGBA").resize((art, art), Image.LANCZOS)
    tile.putalpha(squircle_mask(art))
    out = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
    off = (canvas - art) // 2
    out.paste(tile, (off, off), tile)
    return out


# macOS: Apple's icon grid, 824 of 1024 pixels with room around it, as every Dock icon has.
mac = icon(1024, 824)
# Windows and Linux icons fill nearly all of their square.
other = icon(1024, 960)

tmp = tempfile.mkdtemp()
iconset = os.path.join(tmp, "FreqDroid.iconset")
os.makedirs(iconset)
for pt in (16, 32, 128, 256, 512):
    mac.resize((pt, pt), Image.LANCZOS).save(f"{iconset}/icon_{pt}x{pt}.png")
    mac.resize((pt * 2, pt * 2), Image.LANCZOS).save(f"{iconset}/icon_{pt}x{pt}@2x.png")
subprocess.run(["iconutil", "-c", "icns", iconset, "-o", "desktopApp/icons/macos.icns"], check=True)
shutil.rmtree(tmp)

other.resize((256, 256), Image.LANCZOS).save(
    "desktopApp/icons/windows.ico",
    sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
)
other.resize((512, 512), Image.LANCZOS).save("desktopApp/icons/linux.png")
# Conveyor's: PNG sets it turns into each system's format (conveyor.conf, app.*.icons).
for name, img in (("mac", mac), ("other", other)):
    folder = f"desktopApp/icons/{name}"
    os.makedirs(folder, exist_ok=True)
    for px in (16, 32, 48, 64, 128, 256, 512, 1024):
        img.resize((px, px), Image.LANCZOS).save(f"{folder}/icon-{px}.png")

# The window's and, run from Gradle, the Dock's: macOS's shape.
mac.resize((512, 512), Image.LANCZOS).save("desktopApp/src/desktopMain/resources/icon.png")
