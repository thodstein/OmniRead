#!/usr/bin/env python3
"""OmniRead donor integration manager ("Frankenstein" pipeline).

Python is allowed in OmniRead tooling (AGENTS.md v1.4.0). This script:
  * downloads pinned extra resources with SHA-256 verification (SQLite amalgamation),
  * copies integrated donors from third_party/<donor> into the product tree
    (server resources / NDK C++ sources) according to tools/donor_integration.json,
  * writes third_party/integration.lock.json with SHA-256 of every integrated file,
  * verifies integrated files against the lock (--check) so updates are reproducible.

Usage:
  python tools/update_donors.py --all          # ensure extras, integrate, lock, verify
  python tools/update_donors.py --update       # re-copy from third_party and re-lock
  python tools/update_donors.py --check        # verify integrated files against the lock
  python tools/update_donors.py --sync-donors  # run tools/sync-donors.sh first (needs bash)
  python tools/update_donors.py --status
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CONFIG = ROOT / "tools" / "donor_integration.json"
DONORS = ROOT / "third_party" / "donors.json"
LOCK = ROOT / "third_party" / "integration.lock.json"
CACHE = ROOT / "third_party" / ".cache"


def load_json(path: Path):
    with path.open("r", encoding="utf-8") as f:
        return json.load(f)


def save_json(path: Path, data) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, ensure_ascii=False, indent=2, sort_keys=True)
        f.write("\n")


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def donor_pin(donor_id: str) -> str:
    if not DONORS.exists():
        return ""
    data = load_json(DONORS)
    for d in data.get("donors", []):
        if d.get("id") == donor_id:
            return d.get("commit") or d.get("ref") or ""
    return ""


def ensure_extras(fetch: bool) -> None:
    cfg = load_json(CONFIG)
    for extra in cfg.get("pinned_extras", []):
        dest = ROOT / extra["dest"]
        dest.mkdir(parents=True, exist_ok=True)
        missing = [m for m in extra["members"] if not (dest / m).is_file()]
        if not missing:
            print(f"[extras] ok: {extra['name']} -> {extra['dest']}")
            continue
        if not fetch:
            raise SystemExit(f"missing pinned extra files in {extra['dest']}: {missing}")
        CACHE.mkdir(parents=True, exist_ok=True)
        archive = CACHE / (extra["name"] + ".zip")
        if not archive.is_file():
            print(f"[extras] downloading {extra['url']}")
            urllib.request.urlretrieve(extra["url"], archive)
        digest = sha256_file(archive)
        expected = (extra.get("sha256") or "").lower()
        if expected and expected != "sha256_to_fill" and digest != expected:
            raise SystemExit(f"sha256 mismatch for {extra['name']}: {digest} != {expected}")
        with zipfile.ZipFile(archive) as zf:
            names = zf.namelist()
            prefix = names[0].split("/")[0] if names else ""
            for member in extra["members"]:
                entry = f"{prefix}/{member}" if prefix else member
                if entry not in names:
                    raise SystemExit(f"{extra['name']} has no member {entry}")
                with zf.open(entry) as src, (dest / member).open("wb") as out:
                    shutil.copyfileobj(src, out)
        print(f"[extras] extracted {extra['name']} -> {extra['dest']} ({len(extra['members'])} files)")


def sync_donors_with_bash() -> None:
    script = ROOT / "tools" / "sync-donors.sh"
    bash = shutil.which("bash")
    if bash is None:
        candidate = Path(r"C:\Program Files\Git\bin\bash.exe")
        bash = str(candidate) if candidate.is_file() else None
    if not bash:
        raise SystemExit("bash not found; run tools/sync-donors.sh manually")
    print("[donors] running tools/sync-donors.sh")
    subprocess.run([bash, "-lc", f"cd '{ROOT.as_posix()}' && bash tools/sync-donors.sh"], check=True)


def integrate(update: bool) -> dict:
    cfg = load_json(CONFIG)
    ensure_extras(fetch=update)
    lock = {"schema": 1, "integrations": {}}
    for item in cfg["integrations"]:
        donor = item["id"]
        src_dir = ROOT / item["source"]
        dst_dir = ROOT / item["target"]
        files = item["files"]
        entries = {}
        for rel in files:
            src = src_dir / rel
            dst = dst_dir / rel
            if update:
                if not src.is_file():
                    raise SystemExit(f"missing donor source file: {src} (run --sync-donors)")
                dst.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(src, dst)
            if not dst.is_file():
                raise SystemExit(f"integrated file missing: {dst} (run --update)")
            entries[rel] = {"sha256": sha256_file(dst), "bytes": dst.stat().st_size}
        lock["integrations"][donor] = {
            "source": item["source"],
            "target": item["target"],
            "pin": donor_pin(donor),
            "files": entries,
        }
        total = sum(e["bytes"] for e in entries.values())
        print(f"[integrate] {donor}: {len(files)} files, {total} bytes -> {item['target']}")
    LOCK.parent.mkdir(parents=True, exist_ok=True)
    save_json(LOCK, lock)
    return lock


def check() -> int:
    cfg = load_json(CONFIG)
    if not LOCK.is_file():
        print("FAIL: third_party/integration.lock.json missing (run --update)")
        return 1
    lock = load_json(LOCK)
    failures = 0
    for item in cfg["integrations"]:
        donor = item["id"]
        dst_dir = ROOT / item["target"]
        recorded = lock.get("integrations", {}).get(donor, {}).get("files", {})
        for rel in item["files"]:
            dst = dst_dir / rel
            if not dst.is_file():
                print(f"FAIL {donor}:{rel} missing")
                failures += 1
                continue
            want = recorded.get(rel, {}).get("sha256")
            got = sha256_file(dst)
            if want != got:
                print(f"FAIL {donor}:{rel} sha256 {got} != locked {want}")
                failures += 1
    # extras presence
    for extra in cfg.get("pinned_extras", []):
        dest = ROOT / extra["dest"]
        for member in extra["members"]:
            if not (dest / member).is_file():
                print(f"FAIL extras:{extra['name']}/{member} missing")
                failures += 1
    if failures:
        print(f"donor integration check: FAIL ({failures} issues)")
        return 1
    total = sum(len(v["files"]) for v in lock.get("integrations", {}).values())
    print(f"donor integration check: PASS ({len(cfg['integrations'])} donors, {total} files locked)")
    return 0


def status() -> int:
    cfg = load_json(CONFIG)
    lock = load_json(LOCK) if LOCK.is_file() else {"integrations": {}}
    print(f"{'donor':22} {'pin':12} {'files':>5} {'target'}")
    for item in cfg["integrations"]:
        donor = item["id"]
        info = lock.get("integrations", {}).get(donor, {})
        pin = (info.get("pin") or donor_pin(donor) or "-")[:12]
        print(f"{donor:22} {pin:12} {len(item['files']):>5} {item['target']}")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description="OmniRead donor integration manager")
    ap.add_argument("--update", action="store_true", help="copy donor files into product tree and refresh lock")
    ap.add_argument("--check", action="store_true", help="verify integrated files against integration.lock.json")
    ap.add_argument("--all", action="store_true", help="ensure extras + update + check")
    ap.add_argument("--sync-donors", action="store_true", help="run tools/sync-donors.sh before updating")
    ap.add_argument("--status", action="store_true", help="print integrated donor table")
    args = ap.parse_args()
    if args.sync_donors:
        sync_donors_with_bash()
    if args.all:
        args.update = True
        args.check = True
    if args.status:
        return status()
    if args.update:
        integrate(update=True)
    if args.check:
        return check()
    if not (args.update or args.check or args.sync_donors):
        ap.print_help()
    return 0


if __name__ == "__main__":
    sys.exit(main())
