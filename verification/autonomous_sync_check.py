#!/usr/bin/env python3
"""
PR-005 — the autonomous WHO sync, checked without a network and without secrets.

Two artefacts have to stay true to each other and to the app:

  * `.github/workflows/clinical_cron_bot.yml` — the schedule, the runner, the dependency
    install, the four secret names, and shell that is syntactically valid;
  * `scripts/autonomous_capsules_sync.py` — the four-quadrant contract, the evidence gate
    that refuses unsourced doses, the KV endpoint, and the rule that no credential ever
    appears in the repository.

The checks that matter most here are the negative ones: a fabricated quote must be dropped,
a missing secret must stop the run before any token is spent, and no token value may exist
in a file that git tracks.

Run from the repository root. Exit 0 = all good.
"""

from __future__ import annotations

import importlib.util
import json
import os
import re
import subprocess
import sys
import tempfile
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
WORKFLOW = ROOT / ".github/workflows/clinical_cron_bot.yml"
SCRIPT = ROOT / "scripts/autonomous_capsules_sync.py"

problems: list[str] = []
checks = 0


def check(name: str, ok: bool, detail: str = "") -> None:
    global checks
    checks += 1
    if not ok:
        problems.append(f"{name}: {detail}".rstrip(": "))


# ------------------------------------------------------------------ the workflow file
check("workflow exists", WORKFLOW.is_file())
workflow = WORKFLOW.read_text(encoding="utf-8") if WORKFLOW.is_file() else ""

check("cron is Sunday 21:00 UTC", 'cron: "0 21 * * 0"' in workflow, "expected the Sanaa-midnight schedule")
check("manual trigger present", "workflow_dispatch:" in workflow)
check("runner is ubuntu-latest", "runs-on: ubuntu-latest" in workflow)
check("python 3.11", 'python-version: "3.11"' in workflow)
check("checkout step", "actions/checkout@v4" in workflow)
check("crawl4ai installed", "pip install crawl4ai requests" in workflow)
check("crawl4ai-setup runs", "crawl4ai-setup" in workflow)
check("chromium installed", "playwright install --with-deps chromium" in workflow)
check("runs the sync script", "python scripts/autonomous_capsules_sync.py" in workflow)
check("artifacts uploaded even on failure", "actions/upload-artifact@v4" in workflow and "if: always()" in workflow)
check("no infinite overlap", "concurrency:" in workflow and "cancel-in-progress: false" in workflow)
check("run cannot hang forever", "timeout-minutes:" in workflow)
check("no tabs (YAML forbids them)", "\t" not in workflow)

for secret in ("GEMINI_API_KEY", "CF_ACCOUNT_ID", "CF_KV_NAMESPACE_ID", "CF_API_TOKEN"):
    check(f"secret {secret} wired", f"${{{{ secrets.{secret} }}}}" in workflow)

# The workflow must not carry a value where it should carry a name.
leaked = [tok for tok in ("cf" + "ut_", "AI" + "za", "AQ" + ".Ab8") if tok in workflow]
check("no credential value in the workflow", not leaked, f"found prefix(es) {leaked}")

# Structural validation and shell syntax, when PyYAML happens to be installed.
try:
    import yaml  # type: ignore
except ImportError:
    yaml = None

if yaml is not None and workflow:
    try:
        doc = yaml.safe_load(workflow)
        on = doc.get(True) or doc.get("on")
        check("workflow parses", True)
        check("schedule declared", on and on.get("schedule"), "no schedule block")
        check("four dispatch inputs", on and len(on.get("workflow_dispatch", {}).get("inputs", {})) == 4)
        job = (doc.get("jobs") or {}).get("sync") or {}
        check("single sync job", bool(job))
        steps = job.get("steps") or []
        check("steps declared", len(steps) >= 8, f"{len(steps)} steps")
        broken = []
        for step in steps:
            script_text = step.get("run")
            if not script_text:
                continue
            with tempfile.NamedTemporaryFile("w", suffix=".sh", delete=False) as handle:
                handle.write(script_text)
                path = handle.name
            result = subprocess.run(["bash", "-n", path], capture_output=True, text=True)
            os.unlink(path)
            if result.returncode != 0:
                broken.append(f"{step.get('name')}: {result.stderr.strip()}")
        check("every run block is valid shell", not broken, "; ".join(broken))
    except Exception as error:  # a YAML typo is exactly what this is for
        check("workflow parses", False, str(error))

# ------------------------------------------------------------------ the python script
check("script exists", SCRIPT.is_file())
compile_result = subprocess.run(
    [sys.executable, "-m", "py_compile", str(SCRIPT)], capture_output=True, text=True
)
check("script compiles", compile_result.returncode == 0, compile_result.stderr.strip()[:200])

spec = importlib.util.spec_from_file_location("autonomous_sync", SCRIPT)
module = importlib.util.module_from_spec(spec)  # type: ignore[arg-type]
assert spec and spec.loader
# Register before executing: dataclasses looks its own class up in sys.modules.
sys.modules[spec.name] = module
spec.loader.exec_module(module)  # must import without crawl4ai or requests installed
check("imports without crawl4ai installed", True)

# The exact seven diseases the brief names, and no drift.
expected = {"hypertension", "diabetes", "asthma", "pneumonia", "tuberculosis", "malaria", "cholera"}
check("seven WHO targets", set(module.WHO_TARGETS) == expected, f"got {sorted(module.WHO_TARGETS)}")
for key, target in module.WHO_TARGETS.items():
    check(f"{key} has an https source", all(url.startswith("https://www.who.int/") for url in target.sources))

check(
    "four quadrant names",
    module.QUADRANTS
    == ("quadrant_1_monograph", "quadrant_2_dosing", "quadrant_3_warnings", "quadrant_4_references"),
)

script_text = SCRIPT.read_text(encoding="utf-8")
check('networkidle wait', 'wait_until="networkidle"' in script_text, "the full-render requirement")
check("KV endpoint shape", "/storage/kv/namespaces/{namespace}/values/{key}" in script_text)
check("PUT is used", "session.put(" in script_text)
check("REST, not the deprecated SDK", "google.generativeai" not in script_text and "generativelanguage.googleapis.com" in script_text)
check(
    "model is discovered, not pinned to a retired name",
    "resolve_model" in script_text and not any("1.5" in name for name in module.FALLBACK_MODELS),
)
check("the 1.5 shutdown is documented where it bit us", "shut down on 2025-09-29" in script_text)
check("per-disease isolation", "except Exception" in script_text and "results.append" in script_text)
check("no credential literal in the script", not re.search(r"(cf" + "ut_|[A-I]Iza|AQ\\.Ab8)", script_text))

# Families must be names the app's enum actually has, or a later ingestion step will not match.
enum_source = (ROOT / "app/src/main/java/com/example/core/clinical/ClinicalTopicScopeGuard.kt").read_text(encoding="utf-8")
enum_body = re.search(r"enum class ClinicalTopicFamily\s*\{(.*?)\}", enum_source, re.S)
families = set()
if enum_body:
    clean = re.sub(r"//.*", "", enum_body.group(1))
    clean = re.sub(r"/\*.*?\*/", "", clean, flags=re.S)
    families = set(re.findall(r"^\s*([A-Z][A-Z_]+)\s*,?\s*$", clean, re.M))
check("app enum parsed", len(families) >= 10, f"{len(families)}")
bad_families = {t.family for t in module.WHO_TARGETS.values()} - families
check("targets use real families", not bad_families, f"unknown: {sorted(bad_families)}")

# -------------------------------------------------------------- the evidence gate, proven
source = module.Source(
    url="https://www.who.int/news-room/fact-sheets/detail/pneumonia",
    text=(
        "Pneumonia is a form of acute respiratory infection that affects the lungs.\n"
        "Children with fast breathing and chest indrawing should be referred urgently.\n"
        "Ampicillin 50 mg/kg every 6 hours is given in some settings.\n"
    ),
)
model_json = {
    "quadrant_1_monograph": {
        "definition": "Pneumonia is a form of acute respiratory infection that affects the lungs in children and adults.",
        "burden": "A leading cause of child mortality worldwide according to WHO.",
        "diagnosis": ["Fast breathing"],
        "management_outline": ["Refer urgently"],
        "key_points": ["Chest indrawing is a danger sign"],
    },
    "quadrant_2_dosing": {
        "items": [
            {
                "drug": "Ampicillin",
                "indication": "Pneumonia",
                "adult_dose": "50 mg/kg q6h",
                "paediatric_dose": "50 mg/kg q6h",
                "route": "IV",
                "duration": "",
                "source_quote": "Ampicillin 50 mg/kg every 6 hours",
                "source_url": source.url,
            },
            {
                "drug": "Ceftriaxone",
                "indication": "Pneumonia",
                "adult_dose": "2 g daily",
                "paediatric_dose": "80 mg/kg daily",
                "route": "IV",
                "duration": "5 days",
                "source_quote": "Ceftriaxone 80 mg/kg once daily for five days",
                "source_url": source.url,
            },
        ],
        "note": "",
    },
    "quadrant_3_warnings": {
        "items": [
            {
                "topic": "Referral",
                "text": "Chest indrawing requires urgent referral",
                "severity": "critical",
                "source_quote": "fast breathing and chest indrawing should be referred urgently",
                "source_url": source.url,
            },
            {
                "topic": "Fabricated",
                "text": "Never give oxygen",
                "severity": "critical",
                "source_quote": "oxygen is contraindicated in all cases of pneumonia",
                "source_url": source.url,
            },
        ],
        "note": "",
    },
}
quadrants, audit = module.verify_and_filter(model_json, [source])
check("sourced dose kept", [i["drug"] for i in quadrants["quadrant_2_dosing"]["items"]] == ["Ampicillin"])
check("fabricated dose dropped", [d["drug"] for d in audit["dosing_dropped"]] == ["Ceftriaxone"])
check("sourced warning kept", [i["topic"] for i in quadrants["quadrant_3_warnings"]["items"]] == ["Referral"])
check("fabricated warning dropped", [w["topic"] for w in audit["warnings_dropped"]] == ["Fabricated"])
check("dosing quadrant marked unsourced-safe", quadrants["quadrant_2_dosing"]["sourced"] is True)

# A model that returns nothing usable must fail loudly, not publish an empty capsule.
try:
    module.verify_and_filter({"quadrant_1_monograph": {"definition": "short"}}, [source])
    check("empty output rejected", False)
except module.GenerationError:
    check("empty output rejected", True)

references = module.build_references([source], retrieved_at="2026-12-13T00:00:00Z")
check("references are the fetched URLs, not the model's", references[0]["url"] == source.url)
check("references carry a content hash", len(references[0]["sha256"]) == 64)

payload = module.build_payload(
    target=module.WHO_TARGETS["pneumonia"],
    quadrants=quadrants,
    sources=[source],
    references=references,
    model="check",
    fingerprint=module.source_fingerprint([source], "check"),
    generated_at="2026-12-13T00:00:00Z",
)
check("payload carries all four quadrants", all(key in payload for key in module.QUADRANTS))
check("payload is marked unreviewed", payload["review"]["status"] == "AUTOMATED_UNREVIEWED")
check("payload records provenance", payload["provenance"]["sources"][0]["url"] == source.url)
check("payload is JSON", bool(json.dumps(payload, ensure_ascii=False)))

# ------------------------------------------------------- secrets stop the run, not a bill
clean_env = {k: v for k, v in os.environ.items() if k not in module.REQUIRED_ENV}
result = subprocess.run(
    [sys.executable, str(SCRIPT), "--dry-run", "--only", "malaria"],
    capture_output=True,
    text=True,
    env=clean_env,
    cwd=str(ROOT),
    timeout=120,
)
check("missing secrets exit 2 before any network", result.returncode == 2, f"exit {result.returncode}")
check("missing secrets are named", all(name in result.stderr for name in module.REQUIRED_ENV))

self_test = subprocess.run(
    [sys.executable, str(SCRIPT), "--self-test"], capture_output=True, text=True, cwd=str(ROOT), timeout=180
)
check("--self-test passes", self_test.returncode == 0 and "SELF-TEST PASSED" in self_test.stdout)

# ------------------------------------------------ PR-019 — the ICU capsule's own publisher
#
# The weekly job above publishes the seven WHO capsules. The ICU capsule (the one the gateway cites as
# supporting evidence for the ARDS and weaning protocols) has its own publisher, because it is a
# committed file rather than model output: it must be uploaded from the APK's asset, not generated.
PUBLISHER = ROOT / "scripts/publish_icu_capsule.py"
PUBLISH_WORKFLOW = ROOT / ".github/workflows/publish_icu_capsule.yml"
ICU_CAPSULE = ROOT / "app/src/main/assets/clinical_knowledge/icu_mechanical_ventilation_and_scores.json"

check("PR-019: the ICU capsule exists in the APK's assets", ICU_CAPSULE.is_file())
check("PR-019: the ICU publisher exists", PUBLISHER.is_file())
check("PR-019: the ICU publisher workflow exists", PUBLISH_WORKFLOW.is_file())

if PUBLISHER.is_file():
    compiled = subprocess.run(
        [sys.executable, "-m", "py_compile", str(PUBLISHER)], capture_output=True, text=True
    )
    check("PR-019: the publisher compiles", compiled.returncode == 0, compiled.stderr.strip()[:200])
    publisher_text = PUBLISHER.read_text(encoding="utf-8")
    check(
        "PR-019: the publisher uses the same KV value endpoint",
        "/storage/kv/namespaces/{namespace}/values/{key}" in publisher_text,
    )
    check("PR-019: the publisher PUTs and GETs (upload, then read back)", '"PUT"' in publisher_text and '"GET"' in publisher_text)
    check(
        "PR-019: the publisher refuses to run without secrets (exit 2)",
        "return 2" in publisher_text,
    )
    check(
        "PR-019: the publisher carries no credential literal",
        not re.search(r"(cf" + "ut_|[A-I]Iza|AQ\.Ab8)", publisher_text),
    )
    # The gate, proven on the real file: no blacklisted source, entry ceiling respected.
    dry = subprocess.run(
        [sys.executable, str(PUBLISHER), "--dry-run"], capture_output=True, text=True, cwd=str(ROOT), timeout=120
    )
    check("PR-019: the shipped capsule passes its own gate", dry.returncode == 0, dry.stderr.strip()[:300])
    check("PR-019: the gate names the key and the entry count", "key       : icu_mechanical_ventilation_and_scores" in dry.stdout)
    # And the negative: a capsule with no secrets must exit 2, never 0 — a green run that uploaded
    # nothing is the failure mode this whole file exists to prevent.
    no_secrets = {k: v for k, v in os.environ.items() if k not in ("CF_API_TOKEN", "CF_ACCOUNT_ID")}
    bare = subprocess.run(
        [sys.executable, str(PUBLISHER)], capture_output=True, text=True, env=no_secrets, cwd=str(ROOT), timeout=120
    )
    check("PR-019: no secrets means exit 2, not a silent success", bare.returncode == 2, f"exit {bare.returncode}")
    check("PR-019: the missing secrets are named", "CF_API_TOKEN" in bare.stderr)

if PUBLISH_WORKFLOW.is_file():
    workflow_text = PUBLISH_WORKFLOW.read_text(encoding="utf-8")
    for secret in ("CF_ACCOUNT_ID", "CF_KV_NAMESPACE_ID", "CF_API_TOKEN"):
        check(f"PR-019: publisher workflow wires {secret}", f"${{{{ secrets.{secret} }}}}" in workflow_text)
    # Order, by index: the dry-run gate must appear before the step that reads a token.
    check(
        "PR-019: publisher workflow validates before it spends a token",
        workflow_text.index("--dry-run") < workflow_text.index("python3 scripts/publish_icu_capsule.py $ARG"),
    )
    check(
        "PR-019: a missing secret is reported, not swallowed",
        "CAPSULE NOT UPLOADED" in workflow_text and "exit $CODE" in workflow_text,
    )
    check(
        "PR-019: the probe posts the directive's ARDS question to /ask",
        "/ask" in workflow_text and "neurons_consumed" in workflow_text and "Marino" in workflow_text,
    )
    check("PR-019: publisher workflow asks the live gateway", "/v1/capsules" in workflow_text)
    leaked_workflow = [tok for tok in ("cf" + "ut_", "AI" + "za", "AQ" + ".Ab8") if tok in workflow_text]
    check("PR-019: no credential value in the publisher workflow", not leaked_workflow, f"found {leaked_workflow}")

# The bundled copy the engine falls back to must equal the APK's asset: one text, not two.
SYNC_BUNDLE = ROOT / "scripts/sync_icu_capsule_bundle.py"
check("PR-019: the bundle generator exists", SYNC_BUNDLE.is_file())
if SYNC_BUNDLE.is_file():
    in_sync = subprocess.run(
        [sys.executable, str(SYNC_BUNDLE), "--check"], capture_output=True, text=True, cwd=str(ROOT), timeout=120
    )
    check(
        "PR-019: the worker's capsule copy equals the APK's asset",
        in_sync.returncode == 0,
        (in_sync.stdout + in_sync.stderr).strip()[:300],
    )

# The namespace id must be one fact: the same id in both wrangler files and in the publisher's default.
for wrangler in (ROOT / "cloudflare/wrangler.toml", ROOT / "cloudflare-worker/wrangler.toml"):
    text = wrangler.read_text(encoding="utf-8") if wrangler.is_file() else ""
    check(f"PR-019: {wrangler.parent.name}/wrangler.toml binds CAPSULES", 'binding = "CAPSULES"' in text)
    check(
        f"PR-019: {wrangler.parent.name}/wrangler.toml names the directive's namespace",
        "1e136c1aee494a188a3b58557a819ebf" in text,
    )

if problems:
    print("AUTONOMOUS SYNC CHECKS FAILED")
    for problem in problems:
        print("   " + problem)
    sys.exit(1)
print(f"  AUTONOMOUS-SYNC  WHO → KV pipeline checks passed ({checks})")
