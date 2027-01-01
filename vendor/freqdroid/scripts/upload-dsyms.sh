#!/usr/bin/env bash
# Upload an iOS build's dSYMs to GlitchTip so iOS crash stack traces can be symbolicated: the
# iOS counterpart of upload-mapping.sh, with the same token lookup.
#
#   scripts/upload-dsyms.sh [--optional] PATH
#
# PATH        an .xcarchive (its dSYMs/ folder is used), a folder of .dSYM bundles, or one .dSYM.
#             `fastlane ios beta` passes the archive it just built.
# --optional  never fail: a missing token or failed upload only warns.
#
# How: GlitchTip's debug-file API, as `sentry-cli debug-files upload` uses it. Each DWARF file in
# the dSYMs is cut into chunks (GET organizations/<org>/chunk-upload/ says how big), the chunks
# GlitchTip lacks are posted gzipped, then projects/<org>/<project>/files/difs/assemble/ joins
# them; the script polls that until GlitchTip says the file is stored. (files/dsyms/ only takes
# Android ProGuard mappings.) GlitchTip before 7.0 only assembles files of a single chunk (32 MB);
# a bigger dSYM fails there with "not stored" until the server is upgraded.
#
# Token: $GLITCHTIP_AUTH_TOKEN, else `glitchtip.authToken` in local.properties (gitignored),
# else ~/.sentryclirc; `project:write`. Org and project: GLITCHTIP_ORG / GLITCHTIP_PROJECT, as
# buildSrc CrashReportingIds has them (hyprr / freqdroidapp).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
GLITCHTIP_URL="${GLITCHTIP_URL:-https://crash.codeskraps.com}"
GLITCHTIP_ORG="${GLITCHTIP_ORG:-hyprr}"
GLITCHTIP_PROJECT="${GLITCHTIP_PROJECT:-freqdroidapp}"

optional=false
target=""
while [[ $# -gt 0 ]]; do
    case "$1" in
        --optional) optional=true; shift ;;
        -h|--help) sed -n '2,21p' "$0"; exit 0 ;;
        *) target="$1"; shift ;;
    esac
done

fail() {
    if $optional; then
        echo "warning: upload-dsyms: $1" >&2
        exit 0
    fi
    echo "error: upload-dsyms: $1" >&2
    exit 1
}

[[ -n "$target" && -e "$target" ]] || fail "no .xcarchive, dSYM folder or .dSYM given (or not found): ${target:-<none>}"
[[ -d "$target/dSYMs" ]] && target="$target/dSYMs"

# The DWARF files inside the dSYM bundle(s)
dwarf_files=()
while IFS= read -r f; do dwarf_files+=("$f"); done < <(find "$target" -path '*.dSYM/Contents/Resources/DWARF/*' -type f | sort)
[[ ${#dwarf_files[@]} -gt 0 ]] || fail "no DWARF files in $target"

token="${GLITCHTIP_AUTH_TOKEN:-}"
if [[ -z "$token" && -f "$ROOT/local.properties" ]]; then
    token="$(sed -n 's/^glitchtip\.authToken[[:space:]]*=[[:space:]]*//p' "$ROOT/local.properties" | tail -1)"
fi
if [[ -z "$token" && -f "$HOME/.sentryclirc" ]]; then
    token="$(sed -n 's/^token[[:space:]]*=[[:space:]]*//p' "$HOME/.sentryclirc" | tail -1)"
    if [[ -z "$token" ]]; then
        token="$(grep -E '^[[:space:]]*[A-Za-z0-9_-]{20,}[[:space:]]*$' "$HOME/.sentryclirc" | head -1 | tr -d '[:space:]')" || true
    fi
fi
[[ -n "$token" ]] || fail "no GlitchTip token (GLITCHTIP_AUTH_TOKEN, glitchtip.authToken in local.properties, or ~/.sentryclirc); dSYMs not uploaded"

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
# The token goes to Python through a 0600 file, so it never shows up in `ps`.
umask 077
printf '%s' "$token" > "$work/token"

python3 -I - "$GLITCHTIP_URL" "$GLITCHTIP_ORG" "$GLITCHTIP_PROJECT" "$work/token" "${dwarf_files[@]}" <<'PY' \
    || fail "upload failed (see above)"
import gzip, hashlib, json, os, subprocess, sys, time, urllib.error, urllib.request, uuid

base, org, project, token_file, *files = sys.argv[1:]
token = open(token_file).read().strip()

def call(method, url, body=None, content_type=None):
    req = urllib.request.Request(url, data=body, method=method)
    req.add_header("Authorization", f"Bearer {token}")
    if content_type:
        req.add_header("Content-Type", content_type)
    try:
        with urllib.request.urlopen(req, timeout=300) as resp:
            text = resp.read().decode() or "null"
            return json.loads(text)
    except urllib.error.HTTPError as e:
        raise SystemExit(f"{method} {url}: HTTP {e.code} {e.read().decode()[:300]}")

info = call("GET", f"{base}/api/0/organizations/{org}/chunk-upload/")
chunk_size = int(info["chunkSize"])
chunk_url = info["url"] if info["url"].startswith("http") else base + info["url"]
assemble_url = f"{base}/api/0/projects/{org}/{project}/files/difs/assemble/"

def upload_chunk(data, checksum):
    boundary = uuid.uuid4().hex
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file_gzip\"; "
            f"filename=\"{checksum}\"\r\nContent-Type: application/octet-stream\r\n\r\n").encode()
    body += gzip.compress(data) + f"\r\n--{boundary}--\r\n".encode()
    call("POST", chunk_url, body, f"multipart/form-data; boundary={boundary}")

failed = False
for path in files:
    data = open(path, "rb").read()
    total = hashlib.sha1(data).hexdigest()
    pieces = [data[i:i + chunk_size] for i in range(0, len(data), chunk_size)] or [b""]
    chunks = [hashlib.sha1(p).hexdigest() for p in pieces]
    uuids = subprocess.run(["dwarfdump", "--uuid", path], capture_output=True, text=True).stdout.split()
    debug_id = uuids[1].lower() if len(uuids) > 1 and uuids[0] == "UUID:" else None
    name = os.path.basename(path)
    payload = json.dumps({total: {"name": name, "debug_id": debug_id, "chunks": chunks}}).encode()
    label = f"{name} ({len(data) / 1e6:.1f} MB, {len(chunks)} chunk{'s' if len(chunks) > 1 else ''}, {debug_id})"

    state = call("POST", assemble_url, payload, "application/json")[total]
    missing = set(state.get("missingChunks") or [])
    for piece, checksum in zip(pieces, chunks):
        if checksum in missing:
            upload_chunk(piece, checksum)
            missing.discard(checksum)

    # Assembly runs in GlitchTip's worker; "ok" means the debug file is stored
    for _ in range(40):
        state = call("POST", assemble_url, payload, "application/json")[total]
        if state["state"] == "ok":
            print(f"upload-dsyms: stored {label}")
            break
        if state["state"] in ("error", "not_found") and not state.get("missingChunks"):
            break
        time.sleep(3)
    else:
        state = {"state": "timeout"}
    if state["state"] != "ok":
        failed = True
        hint = " (GlitchTip before 7.0 only assembles single-chunk files)" if len(chunks) > 1 else ""
        print(f"upload-dsyms: not stored: {label}, state {state['state']}{hint}", file=sys.stderr)

sys.exit(1 if failed else 0)
PY

echo "upload-dsyms: done ($GLITCHTIP_URL, $GLITCHTIP_ORG/$GLITCHTIP_PROJECT)"
