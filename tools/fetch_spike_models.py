"""Download the Phase 0 spike models at pinned revisions and verify them.

CI and development only. This never ships, and Lekha itself never downloads.

    python3 tools/fetch_spike_models.py --out models nemotron35-int8
"""

import argparse
import hashlib
import json
import pathlib
import urllib.parse
import urllib.request

HUB = "https://huggingface.co"
SKIP = (".gitattributes", ".ipynb_checkpoints/")


def get_json(url):
    with urllib.request.urlopen(url, timeout=60) as response:
        return json.load(response)


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def verify(path, entry):
    """Large files carry a SHA-256 on the hub; small ones a git blob hash."""
    if path.stat().st_size != entry["size"]:
        return False
    if "lfs" in entry:
        return sha256(path) == entry["lfs"]["oid"]
    data = path.read_bytes()
    return hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest() == entry["oid"]


def fetch(name, spec, out):
    repo, revision = spec["repo"], spec["revision"]
    prefix = spec.get("subfolder", "")
    tree = get_json(f"{HUB}/api/models/{repo}/tree/{revision}/{prefix}?recursive=true")
    target = out / name
    for entry in tree:
        path = entry["path"]
        if entry["type"] != "file" or any(skip in path for skip in SKIP):
            continue
        relative = path[len(prefix) + 1 :] if prefix else path
        destination = target / relative
        if destination.exists() and verify(destination, entry):
            continue
        destination.parent.mkdir(parents=True, exist_ok=True)
        url = f"{HUB}/{repo}/resolve/{revision}/{urllib.parse.quote(path)}"
        print(f"{name}: {relative} ({entry['size'] / 1e6:.1f} MB)", flush=True)
        partial = destination.with_name(destination.name + ".part")
        urllib.request.urlretrieve(url, partial)
        if not verify(partial, entry):
            raise SystemExit(f"checksum mismatch for {name}/{relative}")
        partial.replace(destination)
    (target / "SOURCE.txt").write_text(
        f"Source: {HUB}/{repo}\nRevision: {revision}\nLicense: {spec['license']}\n",
        encoding="utf-8",
    )


def main():
    manifest = json.loads(
        pathlib.Path(__file__).with_name("spike_models.json").read_text(encoding="utf-8")
    )
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("models", nargs="+", choices=sorted(manifest))
    parser.add_argument("--out", type=pathlib.Path, default=pathlib.Path("models"))
    args = parser.parse_args()
    for name in args.models:
        fetch(name, manifest[name], args.out)


if __name__ == "__main__":
    main()
