import os

PROJECT_ID = os.getenv("FCM_PROJECT_ID", "freqdroid-11616")
SERVICE_ACCOUNT_PATH = os.getenv(
    "GOOGLE_APPLICATION_CREDENTIALS",
    "/run/secrets/firebase-admin.json",
)
DB_PATH = os.getenv("RELAY_DB_PATH", "/data/relay.db")
LOG_LEVEL = os.getenv("LOG_LEVEL", "INFO")
# FCM takes at most 4096 bytes of data per message. Sealing adds 48 bytes and base64
# a third, so 3000 raw bytes become 4064 (plus the "p"/"v" keys) and still fit.
MAX_BODY_BYTES = int(os.getenv("MAX_BODY_BYTES", "3000"))
FCM_MAX_DATA_BYTES = 4096
# Pushes per device token per minute. A force-exit of 50 trades (exit + fill each)
# fits; a flood with a leaked webhook URL doesn't. 0 disables the limit.
PUSH_RATE_PER_MINUTE = int(os.getenv("PUSH_RATE_PER_MINUTE", "120"))
# Registrations are unauthenticated; cap the table so nobody can fill the disk.
MAX_DEVICES = int(os.getenv("MAX_DEVICES", "50000"))
# Devices with no push, verify or update for this long are deleted. Long on purpose:
# a bot that's stopped for months should still reach the phone when it restarts.
# 0 disables pruning.
PRUNE_AFTER_DAYS = int(os.getenv("PRUNE_AFTER_DAYS", "365"))
# How long a device keeps its row after FCM rejects its token, waiting for the app
# to PUT the rotated one. Devices without a manageSecret are deleted at once.
DEAD_FCM_GRACE_DAYS = int(os.getenv("DEAD_FCM_GRACE_DAYS", "30"))
# GlitchTip (Sentry protocol) DSN for server errors. Unset or empty: nothing is sent.
GLITCHTIP_DSN = os.getenv("GLITCHTIP_DSN", "")
GLITCHTIP_ENVIRONMENT = os.getenv("GLITCHTIP_ENVIRONMENT", "production")
# APNs for iPhones (see apns.py). The .p8 key comes from the Apple Developer site
# (Keys → Apple Push Notifications service). Without a key file or key ID, iPhones
# can't register and the relay serves Android only.
APNS_KEY_PATH = os.getenv("APNS_KEY_PATH", "/run/secrets/apns-key.p8")
APNS_KEY_ID = os.getenv("APNS_KEY_ID", "")
APNS_TEAM_ID = os.getenv("APNS_TEAM_ID", "7NS72XPVSX")
APNS_TOPIC = os.getenv("APNS_TOPIC", "com.codeskraps.freqdroid")
