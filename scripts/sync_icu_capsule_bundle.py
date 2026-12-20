#!/usr/bin/env python3
"""
PR-019 — compile the ICU capsule asset into the module the worker can always read.

## Why a copy exists at all

The capsule is published to Cloudflare KV so it can be corrected without a deploy. But KV is a *network*
dependency at request time, and the thing it supports — the ARDS protocol's supporting highlights — must
never be missing because a namespace was cold, evicted, or never seeded (this repository's CI has no
`CF_API_TOKEN`, so "never seeded" was the live state on the first deploy).

So the engine reads KV first and falls back to a bundled copy of the same file. That makes the guarantee
deterministic — the capsule is in effect on every deploy — while keeping KV as the override. The risk of
a copy is drift, and drift is exactly what this script removes:

    python3 scripts/sync_icu_capsule_bundle.py            # regenerate the module
    python3 scripts/sync_icu_capsule_bundle.py --check     # fail if it is out of date (CI)

The generated module records the sha256 of the asset it came from, and `--check` compares both the bytes
and the hash. A capsule edited without regeneration therefore fails the build instead of silently
publishing one text to the APK and another to the gateway.
"""

from __future__ import annotations

import hashlib
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
ASSET = ROOT / "app/src/main/assets/clinical_knowledge/icu_mechanical_ventilation_and_scores.json"
BUNDLE = ROOT / "cloudflare-worker/src/icu-capsule.bundle.js"


def render(doc: dict, digest: str) -> str:
    body = json.dumps(doc, ensure_ascii=False, indent=2, sort_keys=True)
    return (
        "// GENERATED FILE — do not edit by hand.\n"
        "//\n"
        "// The ICU capsule, compiled from\n"
        "//   app/src/main/assets/clinical_knowledge/icu_mechanical_ventilation_and_scores.json\n"
        "// by `scripts/sync_icu_capsule_bundle.py`. Its sha256 is recorded below and checked by that\n"
        "// script's --check mode, by `verify-gateway.mjs`, and by `verification/autonomous_sync_check.py`:\n"
        "// the APK and the gateway must cite one text, not two.\n"
        "//\n"
        "// It exists because KV is a network dependency at request time. The engine reads KV first and\n"
        "// falls back to this object, so a cold, evicted or unseeded namespace costs the highlights but\n"
        "// never the protocol.\n"
        "\n"
        f"export const ICU_CAPSULE_BUNDLE_SHA256 = \"{digest}\";\n"
        "\n"
        f"export const ICU_CAPSULE_BUNDLE = {body};\n"
    )


def main(argv: list[str]) -> int:
    check_only = "--check" in argv
    if not ASSET.is_file():
        print(f"capsule asset not found: {ASSET}", file=sys.stderr)
        return 1
    raw = ASSET.read_bytes()
    digest = hashlib.sha256(raw).hexdigest()
    doc = json.loads(raw.decode("utf-8"))
    rendered = render(doc, digest)

    if check_only:
        if not BUNDLE.is_file():
            print(f"{BUNDLE.relative_to(ROOT)} is missing — run scripts/sync_icu_capsule_bundle.py")
            return 1
        if BUNDLE.read_text(encoding="utf-8") != rendered:
            print(
                f"{BUNDLE.relative_to(ROOT)} is out of date with {ASSET.relative_to(ROOT)} — "
                "run scripts/sync_icu_capsule_bundle.py"
            )
            return 1
        print(f"  ICU BUNDLE     in sync with the asset (sha256 {digest[:16]}…)")
        return 0

    BUNDLE.write_text(rendered, encoding="utf-8")
    entries = len(doc.get("entries") or [])
    print(f"wrote {BUNDLE.relative_to(ROOT)}: {entries} entries, sha256 {digest}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
