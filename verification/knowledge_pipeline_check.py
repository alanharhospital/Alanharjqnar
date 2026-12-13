#!/usr/bin/env python3
"""
PR-004 — guard the two artefacts a Python file and a Kotlin enum have to agree on.

Two things are checked, both cheap and both of a class that otherwise fails silently:

  1. **The Colab notebook is not broken.** It is JSON, its code cells must parse, and it must load the
     one pipeline module that exists in this repository rather than a private copy.
  2. **The family list is the same on both sides.** `ClinicalTopicFamily` in Kotlin is what decides
     whether a deck is visible or silently dropped by the scope guard; `FAMILIES` in
     `toolbox/markitdown/markitdown_ingest.py` is what decides what the converter will write. A name
     added on one side only is a book that converts fine and never gets used.

Exit 0 = both hold. Run from the repository root.
"""

import ast
import io
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
problems = []
checks = 0


def check(name: str, ok: bool, detail: str = "") -> None:
    global checks
    checks += 1
    if not ok:
        problems.append(f"{name} {detail}".strip())


# ---------------------------------------------------------------- the notebook
notebooks = sorted(ROOT.glob("notebooks/*.ipynb"))
check("notebook.present", bool(notebooks), "no .ipynb under notebooks/")
for path in notebooks:
    try:
        nb = json.loads(io.open(path, encoding="utf-8").read())
    except Exception as error:  # a corpus of cells is easy to break with one stray comma
        problems.append(f"{path.name}: not valid JSON ({error})")
        continue
    code_cells = [cell for cell in nb.get("cells", []) if cell.get("cell_type") == "code"]
    check(f"{path.name}.has.code", bool(code_cells))
    for index, cell in enumerate(code_cells):
        source = "".join(cell.get("source", []))
        try:
            ast.parse(source)
        except SyntaxError as error:
            problems.append(f"{path.name}: code cell {index} does not parse ({error})")
    joined = "".join("".join(cell.get("source", [])) for cell in code_cells)
    check(
        f"{path.name}.uses.the.repository.module",
        "markitdown_ingest" in joined,
        "the notebook must drive toolbox/markitdown/markitdown_ingest.py, not its own copy",
    )

# ---------------------------------------------------------------- the family lists
enum_source = (ROOT / "app/src/main/java/com/example/core/clinical/ClinicalTopicScopeGuard.kt").read_text(
    encoding="utf-8"
)
match = re.search(r"enum class ClinicalTopicFamily\s*\{(.*?)\}", enum_source, re.S)
check("family.enum.found", match is not None)
kotlin_families = set()
if match:
    body = re.sub(r"//.*", "", match.group(1))
    body = re.sub(r"/\*.*?\*/", "", body, flags=re.S)
    kotlin_families = {name for name in re.findall(r"^\s*([A-Z][A-Z_]+)\s*,?\s*$", body, re.M)}

sys.path.insert(0, str(ROOT / "toolbox/markitdown"))
try:
    import markitdown_ingest  # noqa: E402  (stdlib-only at import time, by design)
except Exception as error:  # pragma: no cover
    problems.append(f"pipeline.not.importable: {error}")
    markitdown_ingest = None

if markitdown_ingest is not None:
    python_families = set(markitdown_ingest.FAMILIES)
    check(
        "family.lists.identical",
        python_families == kotlin_families,
        f"only in python: {sorted(python_families - kotlin_families)}; "
        f"only in kotlin: {sorted(kotlin_families - python_families)}",
    )
    check("family.count", len(kotlin_families) >= 10, str(len(kotlin_families)))
    check(
        "cap.agrees",
        markitdown_ingest.MAX_ENTRIES_PER_BOOK
        == int(
            re.search(
                r"MAX_ENTRIES_PER_BOOK\s*=\s*(\d+)",
                (ROOT / "app/src/main/java/com/example/data/remote/ai/DynamicKnowledgeIngestion.kt").read_text(
                    encoding="utf-8"
                ),
            ).group(1)
        ),
        "the converter's cap and the app's cap must be the same number",
    )

if problems:
    print("KNOWLEDGE PIPELINE FAILED")
    for problem in problems:
        print("   " + problem)
    sys.exit(1)
print(f"  KNOWLEDGE-PIPE   notebook + family parity OK ({checks} checks)")
