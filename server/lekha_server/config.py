"""Settings kept in ~/.lekha-server/config.json. The token is created once and never printed to logs."""
import json
import os
import secrets
from dataclasses import dataclass
from pathlib import Path

HOME = Path(os.environ.get("LEKHA_SERVER_HOME", Path.home() / ".lekha-server"))


MODELS = Path.home() / "Developer" / "lekha-asr-test" / "models"
MODEL_FOLDERS = {"tara": MODELS / "tara", "apex": MODELS / "hindi2hinglish-apex"}


@dataclass
class Config:
    token: str
    # Loopback until set up. Use "0.0.0.0" to serve the home network and Tailscale; `allowed_networks`
    # then decides who is let in, so anything else (a public address) gets a 403.
    bind: str = "127.0.0.1"
    port: int = 8787
    allowed_networks: tuple = (
        "127.0.0.0/8", "::1/128",
        "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "fe80::/10",  # home and office networks
        "100.64.0.0/10", "fd7a:115c:a1e0::/48",  # Tailscale
    )
    # Which speech model to use: "tara" or "apex". Switching is this one line (see speech.py).
    speech_model: str = "tara"
    # Empty: the folder that goes with `speech_model` (MODEL_FOLDERS). Set it only for a model kept elsewhere.
    model_folder: str = ""
    claude_model: str = ""  # empty: whatever the Mac's Claude login uses by default
    delete_audio_after: bool = True
    # Even out loudness and mute long silences before the speech model. The original is kept.
    clean_audio: bool = True
    max_upload_mb: int = 600

    def __post_init__(self):
        if not self.model_folder and self.speech_model in MODEL_FOLDERS:
            self.model_folder = str(MODEL_FOLDERS[self.speech_model])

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
