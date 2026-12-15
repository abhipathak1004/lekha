"""Settings kept in ~/.lekha-server/config.json. The token is created once and never printed to logs."""
import json
import os
import secrets
from dataclasses import dataclass
from pathlib import Path

HOME = Path(os.environ.get("LEKHA_SERVER_HOME", Path.home() / ".lekha-server"))


@dataclass
class Config:
    token: str
    # Until Tailscale is set up this stays on the loopback address, so nothing else can reach it.
    bind: str = "127.0.0.1"
    port: int = 8787
    # Which speech model to use. A different pick is a change here (see speech.py).
    speech_model: str = "tara"
    model_folder: str = str(Path.home() / "Developer" / "lekha-asr-test" / "models" / "tara")
    claude_model: str = ""  # empty: whatever the Mac's Claude login uses by default
    delete_audio_after: bool = True
    max_upload_mb: int = 600

    @property
    def data(self) -> Path:
        return HOME / "data"


def load() -> Config:
    HOME.mkdir(mode=0o700, parents=True, exist_ok=True)
    path = HOME / "config.json"
    if not path.exists():
        path.write_text(json.dumps({"token": secrets.token_urlsafe(32)}, indent=2))
        path.chmod(0o600)
    known = {k: v for k, v in json.loads(path.read_text()).items() if k in Config.__dataclass_fields__}
    config = Config(**known)
    config.data.mkdir(mode=0o700, parents=True, exist_ok=True)
    return config
