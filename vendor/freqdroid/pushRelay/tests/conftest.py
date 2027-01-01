import json
import sys
from pathlib import Path

import pytest
import rsa

# The relay is a flat set of modules run from its own directory.
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))


@pytest.fixture
def relay_env(tmp_path, monkeypatch):
    """Environment for importing main.py: a throwaway service account and DB.

    The service account only lets FcmClient be constructed; tests replace
    `main.fcm.send_data`, so it never signs anything.
    """
    _, priv = rsa.newkeys(1024)
    sa = tmp_path / "sa.json"
    sa.write_text(
        json.dumps(
            {
                "type": "service_account",
                "project_id": "test",
                "private_key_id": "x",
                "private_key": priv.save_pkcs1().decode(),
                "client_email": "relay@test.iam.gserviceaccount.com",
                "token_uri": "https://oauth2.googleapis.com/token",
            }
        )
    )
    db_path = tmp_path / "relay.db"
    monkeypatch.setenv("GOOGLE_APPLICATION_CREDENTIALS", str(sa))
    monkeypatch.setenv("RELAY_DB_PATH", str(db_path))
    monkeypatch.delenv("GLITCHTIP_DSN", raising=False)
    return db_path


def load_main():
    """Re-import config and main so they pick up the fixture's environment."""
    import importlib

    import config
    import main

    importlib.reload(config)
    return importlib.reload(main)
