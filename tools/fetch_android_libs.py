"""Download the prebuilt libraries and source the Android build needs, and verify them.

Build time only: the app itself downloads nothing.

    python3 tools/fetch_android_libs.py
"""

import hashlib
import json
import pathlib
import shutil
import tarfile
import tempfile
import urllib.request

TOOLS = pathlib.Path(__file__).resolve().parent
ROOT = TOOLS.parent
TARGET = ROOT / "android" / "app" / "libs"


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def fetch_library(name, spec):
    destination = TARGET / name
    if destination.exists() and sha256(destination) == spec["sha256"]:
        print(f"{name}: present")
        return
    TARGET.mkdir(parents=True, exist_ok=True)
    partial = destination.with_name(name + ".part")
    urllib.request.urlretrieve(spec["url"], partial)
    if sha256(partial) != spec["sha256"]:
        raise SystemExit(f"checksum mismatch for {name}")
    partial.replace(destination)
    print(f"{name}: downloaded")


def fetch_source(name, spec):
    """A source tree pinned by the commit that GitHub puts in the archive's folder name."""
    destination = ROOT / spec["into"]
    marker = destination / ".fetched"
    if marker.exists() and marker.read_text().strip() == spec["folder_prefix"]:
        print(f"{name}: present")
        return
    with tempfile.TemporaryDirectory() as scratch:
        archive = pathlib.Path(scratch) / "source.tar.gz"
        urllib.request.urlretrieve(spec["url"], archive)
        with tarfile.open(archive) as tar:
            top = tar.getnames()[0].split("/")[0]
            if not top.startswith(spec["folder_prefix"]):
                raise SystemExit(f"{name}: unexpected source {top}, wanted {spec['folder_prefix']}")
            tar.extractall(scratch, filter="data")
        if destination.exists():
            shutil.rmtree(destination)
        shutil.move(str(pathlib.Path(scratch) / top), destination)
    marker.write_text(spec["folder_prefix"])
    print(f"{name}: downloaded")


def main():
    manifest = json.loads((TOOLS / "android_libs.json").read_text(encoding="utf-8"))
    for name, spec in manifest.items():
        if name == "sources":
            for source, details in spec.items():
                fetch_source(source, details)
        else:
            fetch_library(name, spec)


if __name__ == "__main__":
    main()
