import time

import aiosqlite


SCHEMA = """
CREATE TABLE IF NOT EXISTS devices (
    device_token       TEXT PRIMARY KEY,
    fcm_token          TEXT NOT NULL,
    platform           TEXT NOT NULL,
    pubkey             BLOB NOT NULL,
    created_at         INTEGER NOT NULL,
    last_used_at       INTEGER NOT NULL,
    manage_secret_hash BLOB,
    fcm_dead_since     INTEGER
);
"""

# Columns added after the first deploy, for databases created before them.
# manage_secret_hash: SHA-256 of the secret that authorises PUT/DELETE; NULL for
# devices registered before it existed. fcm_dead_since: when FCM (or APNs, for iPhones)
# first rejected the current fcm_token as dead; NULL while the token works.
# For platform ios / ios-sandbox, fcm_token holds the APNs device token.
MIGRATIONS = {
    "manage_secret_hash": "ALTER TABLE devices ADD COLUMN manage_secret_hash BLOB",
    "fcm_dead_since": "ALTER TABLE devices ADD COLUMN fcm_dead_since INTEGER",
}


class Db:
    def __init__(self, path: str):
        self.path = path
        self._conn: aiosqlite.Connection | None = None

    async def init(self) -> None:
        self._conn = await aiosqlite.connect(self.path)
        await self._conn.executescript(SCHEMA)
        async with self._conn.execute("PRAGMA table_info(devices)") as cur:
            columns = {row[1] for row in await cur.fetchall()}
        for column, ddl in MIGRATIONS.items():
            if column not in columns:
                await self._conn.execute(ddl)
        await self._conn.commit()

    async def close(self) -> None:
        if self._conn is not None:
            await self._conn.close()
            self._conn = None

    async def put(
        self,
        device_token: str,
        fcm_token: str,
        platform: str,
        pubkey: bytes,
        manage_secret_hash: bytes,
    ) -> None:
        now = int(time.time())
        await self._conn.execute(
            "INSERT OR REPLACE INTO devices "
            "(device_token, fcm_token, platform, pubkey, created_at, last_used_at, "
            "manage_secret_hash) "
            "VALUES (?, ?, ?, ?, ?, ?, ?)",
            (device_token, fcm_token, platform, pubkey, now, now, manage_secret_hash),
        )
        await self._conn.commit()

    async def get(self, device_token: str) -> tuple[str, str, bytes] | None:
        async with self._conn.execute(
            "SELECT fcm_token, platform, pubkey FROM devices WHERE device_token = ?",
            (device_token,),
        ) as cur:
            row = await cur.fetchone()
            return tuple(row) if row else None

    async def get_auth(
        self, device_token: str
    ) -> tuple[bytes, bytes | None, int | None] | None:
        """(pubkey, manage_secret_hash, fcm_dead_since), or None if unknown."""
        async with self._conn.execute(
            "SELECT pubkey, manage_secret_hash, fcm_dead_since "
            "FROM devices WHERE device_token = ?",
            (device_token,),
        ) as cur:
            row = await cur.fetchone()
            return tuple(row) if row else None

    async def update_fcm_token(
        self, device_token: str, fcm_token: str, platform: str | None = None
    ) -> None:
        """New push token (FCM or APNs) and, for iPhones, maybe a new APNs environment."""
        await self._conn.execute(
            "UPDATE devices SET fcm_token = ?, platform = COALESCE(?, platform), "
            "fcm_dead_since = NULL WHERE device_token = ?",
            (fcm_token, platform, device_token),
        )
        await self._conn.commit()

    async def claim(self, device_token: str, manage_secret_hash: bytes) -> bool:
        """Set the secret on a device that has none. False if it already has one."""
        cur = await self._conn.execute(
            "UPDATE devices SET manage_secret_hash = ? "
            "WHERE device_token = ? AND manage_secret_hash IS NULL",
            (manage_secret_hash, device_token),
        )
        await self._conn.commit()
        return cur.rowcount == 1

    async def mark_fcm_dead(self, device_token: str) -> None:
        await self._conn.execute(
            "UPDATE devices SET fcm_dead_since = ? "
            "WHERE device_token = ? AND fcm_dead_since IS NULL",
            (int(time.time()), device_token),
        )
        await self._conn.commit()

    async def delete(self, device_token: str) -> None:
        await self._conn.execute(
            "DELETE FROM devices WHERE device_token = ?", (device_token,)
        )
        await self._conn.commit()

    async def count(self) -> int:
        async with self._conn.execute("SELECT COUNT(*) FROM devices") as cur:
            return (await cur.fetchone())[0]

    async def prune(self, inactive_before: int | None, dead_before: int) -> int:
        """Delete devices unused since `inactive_before` (None: keep them), and
        devices whose FCM token has been dead since before `dead_before`."""
        cur = await self._conn.execute(
            "DELETE FROM devices WHERE fcm_dead_since < ? "
            "OR (? IS NOT NULL AND last_used_at < ?)",
            (dead_before, inactive_before, inactive_before),
        )
        await self._conn.commit()
        return cur.rowcount

    async def touch(self, device_token: str) -> None:
        await self._conn.execute(
            "UPDATE devices SET last_used_at = ? WHERE device_token = ?",
            (int(time.time()), device_token),
        )
        await self._conn.commit()
