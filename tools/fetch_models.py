#!/usr/bin/env python3
"""OmniRead model fetcher (Python allowed in tooling since v1.4.0).

Downloads pre-converted ONNX/GGML/Bergamot artifacts listed in assets/models_manifest.json,
verifies pinned SHA-256 when available and unpacks .tar.bz2 archives into --dest.

Examples:
  python tools/fetch_models.py --list
  python tools/fetch_models.py --dest models --only sherpa-kokoro-multi-lang
  python tools/fetch_models.py --check --dest models
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
import tarfile
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MANIFEST = ROOT / "assets" / "models_manifest.json"


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def load_manifest() -> list:
    data = json.loads(MANIFEST.read_text(encoding="utf-8"))
    return data.get("models", [])


def list_models(models: list) -> int:
    print(f"{'id':34} {'kind':12} {'flavor':8} {'sha256':10} file")
    for m in models:
        sha = (m.get("sha256") or "")
        print(f"{m.get('id', ''):34} {m.get('kind', ''):12} {m.get('flavor', ''):8} {(sha[:10] or '-'):10} {m.get('file', '')}")
    return 0


def verify(models: list, dest: Path) -> int:
    failures = 0
    for m in models:
        f = dest / m["file"]
        if not f.is_file():
            print(f"missing: {m['id']} ({f})")
            failures += 1
            continue
        expected = (m.get("sha256") or "").lower()
        if not expected:
            print(f"unhashed: {m['id']} (sha256 not pinned in manifest)")
            continue
        got = sha256_file(f)
        if got != expected:
            print(f"FAIL {m['id']}: sha256 {got} != {expected}")
            failures += 1
        else:
            print(f"ok {m['id']}")
    return 1 if failures else 0


def fetch(models: list, dest: Path, only: set[str] | None) -> int:
    dest.mkdir(parents=True, exist_ok=True)
    for m in models:
        if only and m.get("id") not in only:
            continue
        url = m.get("url") or ""
        if not url:
            print(f"skip {m.get('id')}: no url")
            continue
        target = dest / m["file"]
        expected = (m.get("sha256") or "").lower()
        if target.is_file():
            got = sha256_file(target)
            if not expected or got == expected:
                print(f"cached {m['id']}")
                _extract_if_needed(target, dest, m)
                continue
            print(f"re-download {m['id']}: checksum changed")
        print(f"download {m['id']} <- {url}")
        tmp = target.with_suffix(target.suffix + ".part")
        urllib.request.urlretrieve(url, tmp)
        got = sha256_file(tmp)
        if expected and got != expected:
            tmp.unlink(missing_ok=True)
            print(f"FAIL {m['id']}: sha256 {got} != {expected}")
            continue
        if not expected:
            print(f"WARN {m['id']}: sha256 not pinned in manifest; got {got}")
        tmp.replace(target)
        _extract_if_needed(target, dest, m)
    return 0


def _extract_if_needed(archive: Path, dest: Path, model: dict) -> None:
    if archive.suffix == ".bz2":
        out = dest / archive.name[: -len(".tar.bz2")]
        marker = out / ".extracted"
        if marker.exists():
            return
        out.mkdir(parents=True, exist_ok=True)
        print(f"extract {archive.name} -> {out}")
        with tarfile.open(archive, "r:bz2") as tf:
            tf.extractall(out)
        marker.write_text("ok\n", encoding="ascii")


def main() -> int:
    ap = argparse.ArgumentParser(description="OmniRead model fetcher")
    ap.add_argument("--dest", default="models", help="destination directory (default: models)")
    ap.add_argument("--only", action="append", help="fetch only these model ids (repeatable)")
    ap.add_argument("--list", action="store_true", help="list manifest entries")
    ap.add_argument("--check", action="store_true", help="verify already downloaded files")
    args = ap.parse_args()
    models = load_manifest()
    if args.list:
        return list_models(models)
    dest = Path(args.dest)
    if not dest.is_absolute():
        dest = ROOT / dest
    if args.check:
        return verify(models, dest)
    return fetch(models, dest, set(args.only) if args.only else None)


if __name__ == "__main__":
    sys.exit(main())
