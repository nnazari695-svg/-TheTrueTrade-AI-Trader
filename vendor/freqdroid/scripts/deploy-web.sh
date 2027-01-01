#!/bin/sh
# Builds the web release and puts it on freqdroid.com: the app at https://freqdroid.com/app/ and
# the zip at https://freqdroid.com/download/. Run from a clean checkout of main, after the tag.
# The nginx locations are in website/nginx/freqdroid.com.conf (see docs/web-release.md).
set -eu
cd "$(dirname "$0")/.."

HOST=${HOST:-me}
APP_DIR=/var/www/freqdroid-app
DOWNLOAD_DIR=/var/www/freqdroid-download
VERSION=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' buildSrc/src/main/kotlin/com/codeskraps/freqdroid/ConfigData.kt)
NAME=freqdroid-web-$VERSION
ZIP=webApp/build/release/$NAME.zip

./gradlew :webApp:webZip
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
unzip -q "$ZIP" -d "$TMP"
APP=$TMP/$NAME/app

# The hosted copy only: Umami's page count of /app/ (webApp/hosted/umami.html), before </head>.
grep -q '</head>' "$APP/index.html" || { echo "No </head> in index.html" >&2; exit 1; }
awk -v snippet=webApp/hosted/umami.html \
    '/<\/head>/ { while ((getline line < snippet) > 0) print line } { print }' \
    "$APP/index.html" > "$TMP/index.html" && mv "$TMP/index.html" "$APP/index.html"

ssh "$HOST" "mkdir -p $APP_DIR $DOWNLOAD_DIR"

# The .wasm files first, so the new freqdroid.js never points at one that isn't there yet. The
# previous release's stay a week for pages that were open during the deploy.
# Compare by checksum, and don't copy times: the zip dates every file 1980-02-01, so rsync's
# size-and-time check skipped a changed freqdroid.js or sw.js of the same size (4.5.1 kept
# 4.5.0's, which pointed at a .wasm the week's cleanup had removed). Uploaded files get the
# upload time, which is what that cleanup goes by.
rsync -rc "$APP"/*.wasm "$HOST:$APP_DIR/"
rsync -rc --delete --exclude '*.wasm' "$APP/" "$HOST:$APP_DIR/"
KEEP=$(cd "$APP" && for f in *.wasm; do printf " ! -name %s" "$f"; done)
ssh "$HOST" "find $APP_DIR -maxdepth 1 -name '*.wasm' -mtime +7 $KEEP -delete"

rsync -t "$ZIP" "$HOST:$DOWNLOAD_DIR/"
ssh "$HOST" "cp $DOWNLOAD_DIR/$NAME.zip $DOWNLOAD_DIR/freqdroid-web-latest.zip \
    && chmod -R u=rwX,go=rX $APP_DIR $DOWNLOAD_DIR"

echo "Deployed $VERSION:"
curl -fsS -o /dev/null -w "  https://freqdroid.com/app/ %{http_code}\n" https://freqdroid.com/app/
curl -fsS -o /dev/null -w "  https://freqdroid.com/download/$NAME.zip %{http_code}\n" "https://freqdroid.com/download/$NAME.zip"
