#!/bin/sh
# Builds the desktop packages with Conveyor and puts them on freqdroid.com/desktop: the Mac,
# Windows and Linux packages, and the update metadata installed apps check. The page at /desktop/
# is the website's (website/content/desktop/), not Conveyor's download.html, which isn't uploaded;
# it reads the version from metadata.properties. Run from
# a clean checkout of main, after the tag. Setup and signing: docs/desktop-release.md; the nginx
# location is in website/nginx/freqdroid.com.conf.
#
# NO_MAC=1 leaves the Mac out: Conveyor builds only the Windows and Linux machines (make site
# otherwise waits for Apple's notarization), and nothing of the Mac is uploaded. For a release
# while Apple hasn't notarized it; the website's page shows the Mac as coming until
# [params.desktop] macLive in website/hugo.toml is true.
# OUT=<dir> builds somewhere other than output/ (which it empties first).
set -eu
cd "$(dirname "$0")/.."

HOST=${HOST:-me}
DIR=/var/www/freqdroid-desktop
OUT=${OUT:-output}

if [ -n "${FREQDROID_TEST_BUILD:-}" ]; then
    echo "FREQDROID_TEST_BUILD is set: a test build sends no crash reports and must not ship." >&2
    exit 1
fi

./gradlew :desktopApp:desktopJar
rm -rf "$OUT"
if [ -n "${NO_MAC:-}" ]; then
    conveyor -K "app.machines=[windows.amd64,linux.amd64.glibc]" make -o "$OUT" site
else
    conveyor make -o "$OUT" site
fi

VERSION=$(sed -n 's/^app.version=//p' "$OUT/metadata.properties")
[ -n "$VERSION" ] || { echo "No app.version in $OUT/metadata.properties" >&2; exit 1; }

# Notarized? Until Apple turns notarization on for the team, Macs warn on first launch and the
# user has to allow it in System Settings → Privacy & Security (docs/desktop-release.md).
if [ -z "${NO_MAC:-}" ]; then
    TMP=$(mktemp -d)
    trap 'rm -rf "$TMP"' EXIT
    unzip -q "$OUT/freqdroid-$VERSION-mac-aarch64.zip" -d "$TMP"
    if spctl --assess --type execute "$TMP"/*.app 2>/dev/null; then
        echo "Mac app: notarized."
    else
        echo "WARNING: the Mac app is signed but NOT notarized:" >&2
        spctl --assess --type execute -vv "$TMP"/*.app >&2 || true
    fi
fi

# Windows ships through the Microsoft Store (docs/desktop-release.md): of the website's Windows
# files only the portable zip is uploaded.
MAC=
if [ -n "${NO_MAC:-}" ]; then
    echo "NO_MAC is set: no Mac packages on the site."
    MAC="--exclude freqdroid-*-mac-*.zip --exclude appcast-*.rss --exclude launch.mac"
fi
WINDOWS="--exclude *.msix --exclude freqdroid.exe --exclude updatecheck.exe
         --exclude freqdroid.appinstaller --exclude install.ps1 --exclude freqdroid.crt
         --exclude download.html --exclude icon.png"

# Conveyor's own download page, from releases before the website had one, would shadow nothing
# (nginx serves /desktop/ from Hugo) but shouldn't linger.
ssh "$HOST" "mkdir -p $DIR/debian && rm -f $DIR/download.html $DIR/icon.png"

# The packages first, then the metadata that points at them (Sparkle's appcasts, the apt repo's
# index, metadata.properties), so an update check never finds a package that isn't there yet.
# The patterns go to rsync as they are: no globbing while they're expanded.
META="--exclude appcast-*.rss
      --exclude metadata.properties --exclude debian/Packages* --exclude debian/Release
      --exclude debian/InRelease"
set -f
# shellcheck disable=SC2086
rsync -rt $WINDOWS $MAC $META "$OUT/" "$HOST:$DIR/"
# shellcheck disable=SC2086
rsync -rt $WINDOWS $MAC "$OUT/" "$HOST:$DIR/"
set +f

# The previous release's packages stay a week for updates that were already downloading.
KEEP=$(cd "$OUT" && for f in freqdroid-*mac* freqdroid-*linux* freqdroid-*windows* debian/*.deb; do printf " ! -name %s" "$(basename "$f")"; done)
ssh "$HOST" "find $DIR $DIR/debian -maxdepth 1 -type f \( -name 'freqdroid-*' -o -name '*.deb' \) \
    -mtime +7 $KEEP -delete; chmod -R u=rwX,go=rX $DIR"

echo "Deployed $VERSION:"
CHECK="freqdroid-$VERSION-mac-aarch64.zip appcast-aarch64.rss"
[ -z "$MAC" ] || CHECK=
for f in "" $CHECK "freqdroid-$VERSION-windows-amd64.zip" "freqdroid-$VERSION-linux-amd64.tar.gz" \
    debian/InRelease; do
    curl -fsS -o /dev/null -w "  https://freqdroid.com/desktop/$f %{http_code}\n" "https://freqdroid.com/desktop/$f"
done
