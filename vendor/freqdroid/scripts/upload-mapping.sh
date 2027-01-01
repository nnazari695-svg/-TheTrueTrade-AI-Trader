#!/usr/bin/env bash
# Archive an R8 mapping file and upload it to GlitchTip so Android stack traces are
# retraced. See docs/crash-reporting.md. (From Weekly Weather, sBrowser, Gas On Route and Hyprr.)
#
#   scripts/upload-mapping.sh [--optional] [--archive-dir DIR --archive-name NAME] [MAPPING]
#
# MAPPING        mapping.txt or mapping.txt.gz
#                (default: app/build/outputs/mapping/release/mapping.txt)
# --archive-dir  also save a gzipped copy as DIR/NAME-<map id>.txt.gz before uploading.
#                The map id (first 8 hex of R8's pg_map_id) is the same id stack frames
#                carry as `r8-map-id-…`, and keeps a rebuild from clobbering a shipped one.
# --optional     never fail: a missing token or failed upload only warns. Used by the
#                Gradle hook so a signed-bundle build never breaks on GlitchTip.
#
# Token: $GLITCHTIP_AUTH_TOKEN, else `glitchtip.authToken` in local.properties
# (gitignored), else ~/.sentryclirc. Create it in GlitchTip → Profile → Auth Tokens with `project:write`.
# Re-uploading the same mapping is a no-op: GlitchTip dedupes by checksum.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
GLITCHTIP_URL="${GLITCHTIP_URL:-https://crash.codeskraps.com}"
# Slugs come from app/build.gradle.kts (CrashReportingIds) through the Gradle task; blank = nothing to upload to.
GLITCHTIP_ORG="${GLITCHTIP_ORG:-}"
GLITCHTIP_PROJECT="${GLITCHTIP_PROJECT:-}"

optional=false
archive_dir=""
archive_name=""
mapping="$ROOT/app/build/outputs/mapping/release/mapping.txt"
while [[ $# -gt 0 ]]; do
    case "$1" in
        --optional) optional=true; shift ;;
        --archive-dir) archive_dir="$2"; shift 2 ;;
        --archive-name) archive_name="$2"; shift 2 ;;
        -h|--help) sed -n '2,17p' "$0"; exit 0 ;;
        *) mapping="$1"; shift ;;
    esac
done

fail() {
    if $optional; then
        echo "warning: upload-mapping: $1" >&2
        exit 0
    fi
    echo "error: upload-mapping: $1" >&2
    exit 1
}

[[ -f "$mapping" ]] || fail "mapping file not found: $mapping"
[[ -n "$GLITCHTIP_ORG" && -n "$GLITCHTIP_PROJECT" ]] || fail "no GlitchTip project (buildSrc CrashReportingIds, or GLITCHTIP_ORG/GLITCHTIP_PROJECT)"

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# GlitchTip only accepts the plain-text mapping inside a zip, at proguard/<uuid>.txt.
mkdir -p "$work/proguard"
plain="$work/mapping.txt"
if [[ "$mapping" == *.gz ]]; then gzip -dc "$mapping" > "$plain"; else cp "$mapping" "$plain"; fi

map_id="$(sed -n 's/^# pg_map_id: \([0-9a-f]*\).*/\1/p' "$plain" | head -1)"
[[ ${#map_id} -ge 32 ]] || fail "no pg_map_id header in $mapping (not an R8 mapping?)"

if [[ -n "$archive_dir" ]]; then
    [[ -n "$archive_name" ]] || fail "--archive-dir needs --archive-name"
    mkdir -p "$archive_dir"
    archived="$archive_dir/$archive_name-${map_id:0:8}.txt.gz"
    gzip -9 -c "$plain" > "$archived"
    echo "upload-mapping: archived $archived"
fi

# Any UUID is accepted (GlitchTip tries every mapping of the project against Android
# events); deriving it from pg_map_id keeps it stable for the same build.
uuid="${map_id:0:8}-${map_id:8:4}-${map_id:12:4}-${map_id:16:4}-${map_id:20:12}"
mv "$plain" "$work/proguard/$uuid.txt"
(cd "$work" && zip -q -9 mapping.zip "proguard/$uuid.txt")

token="${GLITCHTIP_AUTH_TOKEN:-}"
if [[ -z "$token" && -f "$ROOT/local.properties" ]]; then
    token="$(sed -n 's/^glitchtip\.authToken[[:space:]]*=[[:space:]]*//p' "$ROOT/local.properties" | tail -1)"
fi
# sentry-cli's own config: `[auth]` + `token=…`, or just the bare token on one line.
if [[ -z "$token" && -f "$HOME/.sentryclirc" ]]; then
    token="$(sed -n 's/^token[[:space:]]*=[[:space:]]*//p' "$HOME/.sentryclirc" | tail -1)"
    if [[ -z "$token" ]]; then
        token="$(grep -E '^[[:space:]]*[A-Za-z0-9_-]{20,}[[:space:]]*$' "$HOME/.sentryclirc" | head -1 | tr -d '[:space:]')" || true
    fi
fi
[[ -n "$token" ]] || fail "no GlitchTip token (GLITCHTIP_AUTH_TOKEN, glitchtip.authToken in local.properties, or ~/.sentryclirc); mapping not uploaded. Retry later with: scripts/upload-mapping.sh ${archived:-$mapping}"

# Header via a 0600 file so the token never shows up in `ps`.
umask 077
printf 'Authorization: Bearer %s\n' "$token" > "$work/auth.header"

status="$(curl -sS -o "$work/response.json" -w '%{http_code}' \
    -H @"$work/auth.header" \
    -F "file=@$work/mapping.zip" \
    "$GLITCHTIP_URL/api/0/projects/$GLITCHTIP_ORG/$GLITCHTIP_PROJECT/files/dsyms/")" \
    || fail "upload request failed"
[[ "$status" == 200 ]] || fail "GlitchTip answered HTTP $status: $(head -c 300 "$work/response.json")"

echo "upload-mapping: uploaded map id ${map_id:0:8} ($uuid) to $GLITCHTIP_URL ($GLITCHTIP_ORG/$GLITCHTIP_PROJECT)"
