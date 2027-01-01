# FreqDroid's web app on nginx, running as an unprivileged user on port 8080.
# BOTS (optional) proxies your bots through the same address, so the browser needs no CORS:
# see README.md.
FROM nginxinc/nginx-unprivileged:stable-alpine
COPY nginx/default.conf /etc/nginx/conf.d/default.conf
COPY --chmod=755 nginx/50-freqdroid-bots.sh /docker-entrypoint.d/50-freqdroid-bots.sh
COPY app/ /usr/share/nginx/html/
EXPOSE 8080
