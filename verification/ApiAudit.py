#!/usr/bin/env python3
"""Static pre-flight for the Compose layer.

Compose/AndroidX cannot be compiled in this sandbox, so these two checks stand in for the
compiler and target exactly the mistake classes that broke CI:

  1. OPT-IN - every use of an @Experimental* API (FlowRow, TopAppBar, ModalBottomSheet, ...)
              must sit inside a scope carrying the matching @OptIn. The Gradle build turns
              these into OPT_IN_USAGE_ERROR, so what looks like a warning is a hard failure.
  2. ICONS  - every `Icons.X.Name` reference must have the matching import.

Exit 0 = clean. Run before every push: python3 verification/ApiAudit.py
"""
import glob
import io
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app/src/main/java/com/example")

EXPERIMENTAL_CALLS = {
    "FlowRow": "ExperimentalLayoutApi",
    "FlowColumn": "ExperimentalLayoutApi",
    "TopAppBar": "ExperimentalMaterial3Api",
    "TopAppBarDefaults": "ExperimentalMaterial3Api",
    "SearchBar": "ExperimentalMaterial3Api",
    "ModalBottomSheet": "ExperimentalMaterial3Api",
    "PullToRefreshBox": "ExperimentalMaterial3Api",
    "OutlinedTextField": None,  # stable; kept as a documented no-op
}

DECL = re.compile(r"^(?:private |internal |public |override |suspend |inline )*fun\s+\w+\s*\(")
CLS = re.compile(r"^(?:private |internal |public |data |sealed |abstract |open |enum )*(?:class|object|interface)\s+\w+")

problems = []


def optin_in_scope(lines, call_idx, marker):
    """True when the enclosing fun/class (or the file) carries @OptIn(marker)."""
    # file-level annotation?
    head = "\n".join(lines[:40])
    if re.search(r"@(?:file:)?OptIn\([^)]*%s" % marker, head):
        return True
    for j in range(call_idx - 1, -1, -1):
        text = lines[j]
        if DECL.match(text) or CLS.match(text):
            block = "\n".join(lines[max(0, j - 8):j])
            return marker in block and "@OptIn" in block
        if "@OptIn" in text and marker in text:
            return True
    return False


def scan(path):
    rel = os.path.relpath(path, ROOT)
    src = io.open(path, encoding="utf-8").read()
    lines = src.splitlines()

    for name, marker in EXPERIMENTAL_CALLS.items():
        if marker is None:
            continue
        for i, line in enumerate(lines):
            if re.search(r"\b%s\s*\(" % name, line) and not line.lstrip().startswith(("import ", "//", "*")):
                if not optin_in_scope(lines, i, marker):
                    problems.append(f"{rel}:{i + 1}: {name} used without @OptIn({marker}::class)")

    imported = set(re.findall(
        r"^import androidx\.compose\.material\.icons\.(?:filled|outlined|default|rounded|automirrored\.filled)\.(\w+)$",
        src, re.M))
    for i, line in enumerate(lines):
        for m in re.finditer(r"Icons\.(?:Filled|Outlined|Default|Rounded|AutoMirrored\.Filled)\.(\w+)", line):
            if m.group(1) not in imported:
                problems.append(f"{rel}:{i + 1}: Icons.{m.group(1)} used without import")


def check_cross_references(files):
    """
    Catch a fully-qualified call to a symbol that does not exist.

    Added after a Sprint 6 edit called `com.example.ui.components.ClinicalRegistrationOverlay`
    while the function was actually named `ClinicianRegistrationOverlay`. The headless harness
    excludes Compose, so only the CI compiler saw it — three pushes later. Any `com.example.*`
    call whose last segment is not a declared function/class/object in the tree is now an error.
    """
    declared = set()
    decl_re = re.compile(r"^\s*(?:public |private |internal |open |abstract |sealed |data |enum |annotation )*"
                         r"(?:class|object|interface|fun|typealias)\s+(?:<[^>]*>\s*)?(\w+)", re.M)
    for path in files:
        with io.open(path, encoding="utf-8") as fh:
            declared.update(decl_re.findall(fh.read()))

    call_re = re.compile(r"\bcom\.example(?:\.[a-z][\w]*)+?\.([A-Z]\w*)\s*[({<]")
    for path in files:
        with io.open(path, encoding="utf-8") as fh:
            text = fh.read()
        for name in call_re.findall(text):
            if name not in declared:
                problems.append(
                    f"{os.path.relpath(path, ROOT)}: calls unknown symbol '{name}'"
                )


def main():
    files = []
    for pat in ("ui/**/*.kt", "core/**/*.kt", "data/**/*.kt", "domain/**/*.kt"):
        files.extend(glob.glob(os.path.join(SRC, pat), recursive=True))
    for path in sorted(files):
        try:
            scan(path)
        except Exception as exc:
            problems.append(f"{os.path.relpath(path, ROOT)}: audit crashed: {exc}")

    check_cross_references(files)

    if problems:
        print(f"API AUDIT FAILED ({len(problems)} problems)")
        for p in problems[:40]:
            print("  " + p)
        return 1
    print("API AUDIT PASSED (opt-in + icons)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
