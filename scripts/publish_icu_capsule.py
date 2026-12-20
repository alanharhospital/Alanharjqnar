#!/usr/bin/env python3
"""
PR-019 — publish the ICU capsule to Cloudflare KV, then read it back and prove it landed.

The gateway reads one capsule from `env.CAPSULES` (namespace `1e136c1aee494a188a3b58557a819ebf`,
key `icu_mechanical_ventilation_and_scores`) and cites it as supporting evidence for the ARDS and
weaning protocols. Until this script existed, the only way to know whether the capsule had reached
Cloudflare was to trust a nightly job's log; the worker could not tell the difference between "no
capsule" and "empty capsule", because both degrade to the same silent fallback.

What this script guarantees, in this order:

  1. **The file is the source of truth.** It uploads the JSON that is committed in
     `app/src/main/assets/clinical_knowledge/`, not a generated paraphrase. If the two ever differ, the
     app and the gateway would be citing different text under the same title.
  2. **The gate runs before the upload.** A capsule that carries a blacklisted source, exceeds the
     entry ceiling, or names a family the app's enum does not have is refused *locally* — no token is
     spent, and nothing half-valid reaches the namespace.
  3. **The read-back is the proof.** A PUT that returns 200 proves the request was accepted; a GET that
     returns the same bytes proves the vault is serving it. The second is the claim worth making.

Usage:

    python3 scripts/publish_icu_capsule.py --dry-run        # validate + print the plan, no network
    python3 scripts/publish_icu_capsule.py                  # upload when the CF_* secrets are present
    python3 scripts/publish_icu_capsule.py --verify-only    # GET and compare, upload nothing

Secrets (never arguments, never a file in the repository):

    CF_ACCOUNT_ID        the account that owns the namespace
    CF_KV_NAMESPACE_ID   optional; defaults to the namespace id in wrangler.toml
    CF_API_TOKEN         a token with "Workers KV Storage: Edit" on that account

Exit codes: 0 success · 2 missing secrets · 1 validation or upload failure. Missing secrets exit 2
*after* local validation, so a run with no token still proves the capsule is publishable.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import pathlib
import re
import sys
import urllib.error
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
CAPSULE = ROOT / "app/src/main/assets/clinical_knowledge/icu_mechanical_ventilation_and_scores.json"
WRANGLER_FILES = (ROOT / "cloudflare/wrangler.toml", ROOT / "cloudflare-worker/wrangler.toml")
KV_VALUE = "https://api.cloudflare.com/client/v4/accounts/{account}/storage/kv/namespaces/{namespace}/values/{key}"

REQUIRED_ENV = ("CF_ACCOUNT_ID", "CF_API_TOKEN")

#: The same ceiling the gateway's own suite enforces on every capsule file: forty entries is the point
#: where a "capsule" stops being digestible and becomes a book with a title pretending otherwise.
MAX_ENTRIES = 40

#: The same blacklist the gateway applies. A capsule from a lecture transcript is not evidence.
FORBIDDEN = re.compile(r"fouda|student\s*note|ملاحظات\s*طلابية", re.IGNORECASE)

#: The app's ClinicalTopicFamily enum is the only vocabulary an entry may use.
FAMILY_ENUM = ROOT / "app/src/main/java/com/example/core/clinical/ClinicalTopicScopeGuard.kt"


def namespace_from_wrangler() -> str | None:
    """The namespace id as the deploy configuration names it — one fact, one home."""
    for file in WRANGLER_FILES:
        if not file.is_file():
            continue
        text = file.read_text(encoding="utf-8")
        match = re.search(r'^\s*id\s*=\s*"([0-9a-f]{32})"\s*$', text, re.MULTILINE)
        if match:
            return match.group(1)
        match = re.search(r'CAPSULES_NAMESPACE\s*=\s*"([0-9a-f]{32})"', text)
        if match:
            return match.group(1)
    return None


def families() -> set[str]:
    if not FAMILY_ENUM.is_file():
        return set()
    body = re.search(r"enum class ClinicalTopicFamily\s*\{(.*?)\}", FAMILY_ENUM.read_text(encoding="utf-8"), re.S)
    if not body:
        return set()
    clean = re.sub(r"//.*", "", body.group(1))
    clean = re.sub(r"/\*.*?\*/", "", clean, flags=re.S)
    return set(re.findall(r"^\s*([A-Z][A-Z_]+)\s*,?\s*$", clean, re.M))


def validate(path: pathlib.Path) -> dict:
    """Everything that can be checked without a network. Returns the parsed document."""
    problems: list[str] = []
    if not path.is_file():
        raise SystemExit(f"capsule not found: {path}")
    raw = path.read_text(encoding="utf-8")
    try:
        doc = json.loads(raw)
    except json.JSONDecodeError as error:
        raise SystemExit(f"capsule is not JSON: {error}") from error

    for field in ("bookId", "bookTitle", "publisher", "edition", "family", "entries"):
        if not doc.get(field):
            problems.append(f"missing field {field!r}")
    if doc.get("bookId") and doc["bookId"] != path.stem:
        problems.append(f"bookId {doc['bookId']!r} must equal the file stem {path.stem!r}")

    entries = doc.get("entries") or []
    if not isinstance(entries, list) or not entries:
        problems.append("entries must be a non-empty list")
    elif len(entries) > MAX_ENTRIES:
        problems.append(f"{len(entries)} entries exceeds the {MAX_ENTRIES} ceiling")
    for index, entry in enumerate(entries if isinstance(entries, list) else []):
        # `family` is a document-level field in the shipped capsules and an entry-level override is
        # allowed; requiring it on every entry would refuse the file the app already ships.
        for field in ("id", "titleEn", "titleAr"):
            if not entry.get(field):
                problems.append(f"entry {index} missing {field!r}")
        family = entry.get("family") or doc.get("family")
        if family and family not in families():
            problems.append(f"entry {index} family {family!r} is not in ClinicalTopicFamily")

    if FORBIDDEN.search(raw):
        problems.append("the capsule names a blacklisted source (lecture notes / student notes)")

    if problems:
        print("CAPSULE VALIDATION FAILED", file=sys.stderr)
        for problem in problems:
            print("   " + problem, file=sys.stderr)
        raise SystemExit(1)

    return doc


def canonical_bytes(doc: dict) -> bytes:
    return json.dumps(doc, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")


def request(method: str, url: str, token: str, body: bytes | None = None) -> tuple[int, bytes]:
    req = urllib.request.Request(url, data=body, method=method)
    req.add_header("Authorization", f"Bearer {token}")
    if body is not None:
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, timeout=60) as response:  # noqa: S310 — https, fixed host
            return response.status, response.read()
    except urllib.error.HTTPError as error:
        return error.code, error.read()
    except urllib.error.URLError as error:
        return 0, str(error.reason).encode("utf-8")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Publish the ICU capsule to Cloudflare KV and verify the read-back.")
    parser.add_argument("--dry-run", action="store_true", help="validate and print the plan; no network")
    parser.add_argument("--verify-only", action="store_true", help="GET the key and compare; no upload")
    parser.add_argument("--namespace", help="override the namespace id (default: from wrangler.toml)")
    parser.add_argument("--account", help="override CF_ACCOUNT_ID")
    args = parser.parse_args(argv)

    doc = validate(CAPSULE)
    entries = len(doc.get("entries") or [])
    local = canonical_bytes(doc)
    digest = hashlib.sha256(local).hexdigest()
    key = doc["bookId"]
    namespace = args.namespace or os.environ.get("CF_KV_NAMESPACE_ID") or namespace_from_wrangler()
    account = args.account or os.environ.get("CF_ACCOUNT_ID", "")

    print(f"capsule   : {CAPSULE.relative_to(ROOT)}")
    print(f"key       : {key}")
    print(f"entries   : {entries} (ceiling {MAX_ENTRIES})")
    print(f"family    : {doc['family']}")
    print(f"sha256    : {digest}")
    print(f"namespace : {namespace or '<unresolved>'}")

    if not namespace:
        print("no namespace id: pass --namespace or add CAPSULES_NAMESPACE to wrangler.toml", file=sys.stderr)
        return 1

    if args.dry_run:
        print("dry run: validated, nothing uploaded")
        return 0

    missing = [name for name in REQUIRED_ENV if not (args.account if name == "CF_ACCOUNT_ID" else os.environ.get(name))]
    if missing:
        print(
            "missing secrets: " + ", ".join(missing) + " — set them in the repository's Actions secrets;",
            file=sys.stderr,
        )
        print("the capsule is valid, but nothing was uploaded and no token was spent.", file=sys.stderr)
        return 2

    token = os.environ["CF_API_TOKEN"]
    url = KV_VALUE.format(account=account, namespace=namespace, key=key)

    if not args.verify_only:
        status, body = request("PUT", url, token, local)
        if status != 200:
            print(f"KV PUT → HTTP {status}: {body[:400].decode('utf-8', 'replace')}", file=sys.stderr)
            return 1
        try:
            payload = json.loads(body.decode("utf-8"))
        except ValueError:
            payload = {}
        if payload and payload.get("success") is False:
            print(f"KV PUT → success=false: {payload.get('errors')}", file=sys.stderr)
            return 1
        print(f"KV PUT    : 200, {len(local)} bytes written")

    status, body = request("GET", url, token)
    if status != 200:
        print(f"KV GET → HTTP {status}: {body[:400].decode('utf-8', 'replace')}", file=sys.stderr)
        return 1
    try:
        remote = json.loads(body.decode("utf-8"))
    except ValueError:
        print("KV GET returned a non-JSON value", file=sys.stderr)
        return 1

    if canonical_bytes(remote) != local:
        print("read-back mismatch: the namespace is serving different content than was uploaded", file=sys.stderr)
        return 1

    print("KV GET    : 200, read-back matches the committed file byte for byte")
    print(f"VERIFIED  : {namespace}/{key} holds {entries} entries (sha256 {digest[:16]}…)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
