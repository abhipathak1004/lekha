"""Download the prebuilt libraries the Android build needs, and verify them.

Build time only: the app itself downloads nothing.

    python3 tools/fetch_android_libs.py
"""

import hashlib
import json
import pathlib
import urllib.request

TOOLS = pathlib.Path(__file__).resolve().parent
TARGET = TOOLS.parent / "android" / "app" / "libs"


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def main():
    manifest = json.loads((TOOLS / "android_libs.json").read_text(encoding="utf-8"))
    TARGET.mkdir(parents=True, exist_ok=True)
    for name, spec in manifest.items():
        destination = TARGET / name
        if destination.exists() and sha256(destination) == spec["sha256"]:
            print(f"{name}: present")
            continue
        partial = destination.with_name(name + ".part")
        urllib.request.urlretrieve(spec["url"], partial)
        if sha256(partial) != spec["sha256"]:
            raise SystemExit(f"checksum mismatch for {name}")
        partial.replace(destination)
        print(f"{name}: downloaded")


if __name__ == "__main__":
    main()
