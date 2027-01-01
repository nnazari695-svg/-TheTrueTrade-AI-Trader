#!/bin/sh
# Turns BOTS="main=http://192.168.1.10:8080 spot=http://freqtrade:8080" into nginx locations that
# proxy /bots/main/… to that bot, websocket included. Only the bots listed are reachable: this is
# not an open proxy. Runs from the nginx image's entrypoint before nginx starts.
set -eu

OUT=/tmp/freqdroid-bots
mkdir -p "$OUT"
rm -f "$OUT"/*.conf
[ -n "${BOTS:-}" ] || exit 0

# Docker's DNS, so bot names like "freqtrade" resolve, and a restarted bot's new IP is picked up.
ns=$(awk '/^nameserver/ { print $2; exit }' /etc/resolv.conf)
case "$ns" in *:*) ns="[$ns]" ;; esac
conf="$OUT/bots.conf"
echo "resolver ${ns:-127.0.0.11} valid=30s ipv6=off;" > "$conf"

for entry in $(echo "$BOTS" | tr ',' ' '); do
    name=${entry%%=*}
    url=${entry#*=}
    url=${url%/}
    if ! echo "$name" | grep -Eq '^[A-Za-z0-9_-]+$'; then
        echo "freqdroid: skipping \"$entry\": the name may only have letters, digits, - and _" >&2
        continue
    fi
    if ! echo "$url" | grep -Eq '^https?://[^/]+$'; then
        echo "freqdroid: skipping \"$entry\": the URL must be http(s)://host[:port], without a path" >&2
        continue
    fi
    var=freqdroid_bot_$(echo "$name" | tr '-' '_')
    cat >> "$conf" <<CONF
location /bots/$name/ {
    set \$$var $url;
    rewrite ^/bots/$name/(.*)\$ /\$1 break;
    proxy_pass \$$var;
    proxy_http_version 1.1;
    proxy_set_header Upgrade \$http_upgrade;
    proxy_set_header Connection \$freqdroid_connection;
    proxy_set_header Host \$proxy_host;
    proxy_read_timeout 1h;
    proxy_buffering off;
}
CONF
    echo "freqdroid: /bots/$name/ → $url"
done
