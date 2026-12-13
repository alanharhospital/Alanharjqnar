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


def _strip_literals(src):
    """Drop string/char/comment content so brace matching cannot be fooled by text."""
    out = []
    i, n = 0, len(src)
    while i < n:
        if src.startswith('"""', i):
            j = src.find('"""', i + 3)
            i = n if j < 0 else j + 3
            continue
        c = src[i]
        if c in ('"', "'"):
            quote = c
            i += 1
            while i < n:
                if src[i] == "\\":
                    i += 2
                    continue
                if src[i] == quote:
                    i += 1
                    break
                i += 1
            continue
        if src.startswith("//", i):
            j = src.find("\n", i)
            i = n if j < 0 else j
            continue
        if src.startswith("/*", i):
            j = src.find("*/", i + 2)
            i = n if j < 0 else j + 2
            continue
        out.append(c)
        i += 1
    return "".join(out)


def _block_after(text, open_idx):
    """Given the index of a '{', return the substring inside its matching '}'."""
    depth = 0
    for i in range(open_idx, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[open_idx + 1:i]
    return text[open_idx + 1:]


def check_scroll_nesting(files):
    """
    Reject a vertical scroller rendered from inside a LazyColumn item.

    This was the Sprint 6 force-close: AlQahwiAssistantSection applied
    `Modifier.verticalScroll(...)` while being composed from a LazyColumn `item { }`, and Compose
    throws "Vertical viewport was given unbounded height" during measure — an instant crash on the
    tap, before anything is drawn, so no try/catch at the screen level can catch it.

    The check is brace-accurate: it finds the LazyColumn body, then each item lambda inside it, then
    the composables actually invoked there. A vertical scroller composed from a bounded parent such
    as a fillMaxSize Box (the registration overlay) is correctly not flagged.
    """
    item_composed = set()
    for path in files:
        with io.open(path, encoding="utf-8") as fh:
            raw = fh.read()
        if "LazyColumn" not in raw:
            continue
        text = _strip_literals(raw)
        for lazy in re.finditer(r"\bLazy(?:Column|Row)\s*[({]", text):
            body = _block_after(text, text.index("{", lazy.start()))
            for item in re.finditer(r"\bitems?\s*[({]", body):
                open_idx = body.index("{", item.start())
                lambda_body = _block_after(body, open_idx)
                item_composed.update(re.findall(r"([A-Z]\w+)\s*\(", lambda_body))

    for path in files:
        with io.open(path, encoding="utf-8") as fh:
            raw = fh.read()
        text = _strip_literals(raw)
        # Only real code counts: the KDoc in this very file names verticalScroll to warn against it.
        if "verticalScroll" not in text:
            continue
        own_lazy = "LazyColumn" in text or "LazyRow" in text
        declared = set(re.findall(r"^\s*fun\s+(\w+)\s*\(", text, re.M))
        if declared & item_composed and not own_lazy:
            problems.append(
                f"{os.path.relpath(path, ROOT)}: verticalScroll inside a Lazy item parent "
                f"(unbounded height -> runtime crash)"
            )


def check_try_around_composable(files):
    """
    Reject `try { ... } catch` wrapping a composable invocation.

    Added after AssistantErrorBoundary shipped with try/catch around `content()`, which the Compose
    compiler rejects outright ("Try catch is not supported around composable function invocations").
    The rule exists because a caught exception leaves the slot table mid-write and corrupts every
    later frame, so this is a hard compile error, not a style preference.

    Precision matters here: flagging every capitalised call would catch `ParcelFileDescriptor.open`
    inside a `withContext` block, which is perfectly legal. So the names are resolved first — only a
    call to a function actually declared `@Composable` in this tree is reported.
    """
    composables = set()
    for path in files:
        with io.open(path, encoding="utf-8") as fh:
            raw = fh.read()
        for m in re.finditer(
            r"@Composable\s*(?:\n\s*@\w+(?:\([^)]*\))?\s*)*\n\s*(?:private |internal |public )?"
            r"fun\s+(\w+)\s*\(",
            raw,
        ):
            composables.add(m.group(1))

    for path in files:
        with io.open(path, encoding="utf-8") as fh:
            raw = fh.read()
        if "@Composable" not in raw:
            continue
        text = _strip_literals(raw)
        for match in re.finditer(r"\btry\s*\{", text):
            depth, i, body = 0, match.end() - 1, ""
            while i < len(text):
                if text[i] == "{":
                    depth += 1
                elif text[i] == "}":
                    depth -= 1
                    if depth == 0:
                        body = text[match.end():i]
                        break
                i += 1
            hit = [c for c in composables if re.search(r"\b" + re.escape(c) + r"\s*\(", body)]
            if hit:
                problems.append(
                    f"{os.path.relpath(path, ROOT)}: try/catch around composable "
                    f"{hit[0]}() (compiler error)"
                )


# --- Exhaustive enum `when` guards ------------------------------------------------------------
# Adding a VaultSource entry is invisible to the headless compile (Compose files are not part of
# it) and only surfaces as a CI compile error. Checking it statically here closes that gap.

ENUM_WATCHLIST = {
    "app/src/main/java/com/example/core/storage/UniversalVaultSearch.kt": "VaultSource",
}


def check_enum_when_exhaustive() -> None:
    import glob
    import re

    for decl_path, enum_name in ENUM_WATCHLIST.items():
        try:
            src = open(decl_path, encoding="utf-8").read()
        except OSError:
            continue
        body = src.split(f"enum class {enum_name}")[1].split(";")[0]
        entries = set(re.findall(r"^\s{4}([A-Z_]+)\(", body, re.M))
        if not entries:
            continue
        problems = []
        for path in glob.glob("app/src/main/java/**/*.kt", recursive=True):
            text = open(path, encoding="utf-8").read()
            for match in re.finditer(r"when\s*\(([^)]*\.source)\)\s*\{", text):
                start = match.end()
                depth, i = 1, start
                while i < len(text) and depth > 0:
                    if text[i] == "{":
                        depth += 1
                    elif text[i] == "}":
                        depth -= 1
                    i += 1
                branch_body = text[start:i]
                if "else ->" in branch_body:
                    continue
                covered = {e for e in entries if f"{enum_name}.{e}" in branch_body}
                missing = sorted(entries - covered)
                if missing:
                    line_no = text[: match.start()].count("\n") + 1
                    problems.append(f"{path}:{line_no} when on {enum_name} misses {missing}")
        if problems:
            print("ENUM WHEN FAILED")
            for problem in problems:
                print("   " + problem)
            raise SystemExit(1)
        print(f"   {enum_name}: all when-expressions exhaustive ({len(entries)} entries)")


# --- Secrets-plugin input safety ---------------------------------------------------------------
# `.env` and `.env.example` are read by the Secrets Gradle Plugin, which folds their contents into
# GENERATED JAVA. A double quote, backtick or non-ASCII character in a comment therefore lands
# inside a Java string literal and fails `compileDebugJavaWithJavac` with "illegal start of
# expression" -- a build error with no line pointing at the offending file. This has already cost
# one red CI run, so it is checked statically from here on.

SECRET_INPUT_FILES = (".env.example", ".env")
FORBIDDEN_IN_SECRET_INPUT = {
    '"': "double quote",
    "'": "single quote",
    "`": "backtick",
    "\\": "backslash",
}


def check_secrets_input_safety() -> None:
    problems_found = []
    for name in SECRET_INPUT_FILES:
        if not os.path.exists(os.path.join(ROOT, name)):
            continue
        with open(os.path.join(ROOT, name), encoding="utf-8") as handle:
            for line_no, line in enumerate(handle, 1):
                stripped = line.rstrip("\n")
                for char, label in FORBIDDEN_IN_SECRET_INPUT.items():
                    if char in stripped:
                        problems_found.append(f"{name}:{line_no} contains a {label}")
                for char in stripped:
                    if ord(char) > 127:
                        problems_found.append(
                            f"{name}:{line_no} contains non-ASCII {char!r}; the Secrets plugin "
                            f"folds this file into generated Java"
                        )
                        break
    if problems_found:
        print("SECRETS INPUT FAILED")
        for problem in problems_found[:20]:
            print("   " + problem)
        raise SystemExit(1)
    print("   .env inputs are Java-literal safe")


# --- Duplicate imports -------------------------------------------------------------------------
# Compose files are not part of the headless compile, so a repeated import line only fails in CI
# ("conflicting import" / redeclaration). Cheap to catch statically.

def check_assistant_isolation(files) -> None:
    """Each engine must report its own identity — no provider may impersonate another.

    This replaced an earlier rule that forbade the Cloudflare gateway anywhere near Case Analyzer.
    That separation is no longer the design: the gateway is now the analyzer's explicit fallback, and
    `AiProviderType.CLOUDFLARE` exists so it can say so honestly. The property that still matters is
    the inverse — a provider must never *call itself* something it is not, because the answer badge and
    the failover log are how an operator diagnoses a failure.
    """
    offenders = []
    for path in files:
        norm = path.replace("\\", "/")
        if not norm.endswith("CloudflareWorkersAiProvider.kt"):
            continue
        body = open(path, encoding="utf-8").read()
        if "AiProviderType.GEMINI" in body:
            offenders.append(norm + " (reports itself as GEMINI)")
    if offenders:
        print("PROVIDER IDENTITY VIOLATED: " + ", ".join(offenders))
        raise SystemExit(1)
    print("   provider identities are honest (gateway reports CLOUDFLARE)")


def check_duplicate_imports(files) -> None:
    found = []
    for path in files:
        seen = {}
        with open(path, encoding="utf-8") as handle:
            for line_no, line in enumerate(handle, 1):
                if line.startswith("import "):
                    key = line.rstrip("\n")
                    if key in seen:
                        found.append(f"{os.path.relpath(path, ROOT)}:{line_no} duplicate {key.strip()}")
                    else:
                        seen[key] = line_no
    if found:
        print("DUPLICATE IMPORTS FAILED")
        for item in found[:20]:
            print("   " + item)
        raise SystemExit(1)
    print("   no duplicate imports")

    # 3. COROUTINE LAUNCH - `scope.launch { }` on a rememberCoroutineScope() needs the
    #    `kotlinx.coroutines.launch` extension import. It is not a member of CoroutineScope, so the
    #    compiler reports "Unresolved reference 'launch' on receiver of type 'CoroutineScope'".
    #    This bit the emergency-clinical-access button in AuthScreen.kt: the file had always delegated
    #    launching to imported helper functions, so the import had never been needed before. The
    #    headless Kotlin suites cannot see Compose files, so this is the only local net for it.
    missing_launch = []
    for path in sorted(glob.glob(os.path.join(SRC, "**", "*.kt"), recursive=True)):
        with io.open(path, encoding="utf-8", errors="replace") as handle:
            text = handle.read()
        if not re.search(r"\.launch\s*\{", text):
            continue
        if re.search(r"^import kotlinx\.coroutines\.launch$", text, re.M):
            continue
        # `runBlocking`/`CoroutineScope(...).launch` at file scope still needs the same extension.
        missing_launch.append(os.path.relpath(path, ROOT))
    if missing_launch:
        print("COROUTINE-LAUNCH FAILED")
        for item in missing_launch[:20]:
            print(f"   {item}: uses .launch {{ }} without `import kotlinx.coroutines.launch`")
        raise SystemExit(1)
    print("   every .launch call site imports kotlinx.coroutines.launch")



def check_assistant_mandated_copy() -> None:
    """The Al-Qahwi tab's welcome banner and status line, asserted where they are written.

    These strings are the deliverable the owner specified verbatim, and Compose cannot be rendered
    headlessly here, so the only way to keep them from drifting in a refactor is to read the source.
    """
    path = os.path.join(SRC, "ui/components/AlQahwiAssistantSection.kt")
    try:
        src = open(path, encoding="utf-8").read()
    except OSError:
        print("MANDATED COPY FAILED")
        print("   missing " + path)
        raise SystemExit(1)

    # PR-003 replaced the tab's own header with the gateway page's three lines. The old header
    # ("أهلاً بك دكتور…") is gone from the source, so asserting it here would fail every build for a
    # string the owner deliberately removed. The *pinned* copy is now what the owner ordered, and it is
    # pinned verbatim because Compose cannot be rendered headlessly.
    required = {
        "header.badge":
            "\u0628\u0648\u0627\u0628\u0629 \u0627\u0644\u0627\u0633\u062a\u0634\u0627\u0631\u0627\u062a "
            "\u0627\u0644\u0633\u0631\u064a\u0631\u064a\u0629 \u0627\u0644\u0645\u062a\u0642\u062f\u0645\u0629",
        "header.title":
            "\u0627\u0644\u0645\u0633\u0627\u0639\u062f \u0627\u0644\u0642\u062d\u0648\u064a: "
            "\u0627\u0644\u0627\u0633\u062a\u0634\u0627\u0631\u064a \u0627\u0644\u0633\u0631\u064a\u0631\u064a "
            "\u0641\u064a \u0625\u062c\u0627\u0628\u062a\u0643 \u0627\u0644\u0637\u0628\u064a\u0629",
        "header.subtitle":
            "\u0645\u0633\u062a\u0634\u0641\u0649 \u0627\u0644\u0623\u0646\u0647\u0627\u0631 "
            "\u0627\u0644\u062a\u062e\u0635\u0635\u064a \u2014 \u0628\u0648\u0627\u0628\u0629 "
            "\u0627\u0644\u0627\u0633\u062a\u0634\u0627\u0631\u0627\u062a \u0627\u0644\u0633\u0631\u064a\u0631\u064a\u0629 "
            "\u0627\u0644\u0645\u062a\u0642\u062f\u0645\u0629",
        "send.button":
            "\u0625\u0631\u0633\u0627\u0644 \u0627\u0644\u0627\u0633\u062a\u0634\u0627\u0631\u0629",
        "disclaimer.footer":
            "\u0627\u0644\u0642\u0631\u0627\u0631 \u0627\u0644\u0646\u0647\u0627\u0626\u064a "
            "\u0644\u0644\u0637\u0628\u064a\u0628 \u0627\u0644\u0645\u0639\u0627\u0644\u062c",
        "provider.badge.tag": "alqahwi_provider_badge",
        # The badge text is now chosen from the observed engine state, so the literal is split; the
        # assertions below check both halves and the state plumbing that selects between them.
        "provider.badge.copy":
            "\u0627\u0644\u0645\u0632\u0648\u062f \u0627\u0644\u0646\u0634\u0637: Cloudflare Workers AI",
        "provider.badge.derived": "AssistantEngineStatus.from(answer)",
        "provider.badge.ready.emoji": "AssistantEngineStatus.READY ->",
        "failure.badge.tag": "alqahwi_answer_failure_badge",
    }
    problems = [name for name, needle in required.items() if needle not in src]
    # An outage must never be presented as the ordinary offline state.
    if "\u0623\u0648\u0641\u0644\u0627\u064a\u0646" in src and "hasFailure" not in src:
        problems.append("offline label not separated from a real outage")

    # ---- The three removals PR-003 ordered, asserted as absences ------------------------------
    # An absence cannot be proven by a grep that finds nothing (that is also what a typo looks like),
    # so each one names the exact symbol that must be gone. A merge that restores the old screen will
    # fail here rather than silently shipping the key fields again.
    forbidden = {
        "keys.gemini.field": "Gemini API Key",
        "keys.groq.field": "Groq API Key",
        "keys.dialog": "AssistantKeyDialog",
        "keys.settings.gear": "alqahwi_settings_button",
        "suggested.cases": "suggestedPrompts(",
    }
    problems += [name for name, needle in forbidden.items() if needle in src]

    if problems:
        print("MANDATED COPY FAILED")
        for problem in problems:
            print("   " + problem)
        raise SystemExit(1)
    print("   Al-Qahwi header copy present verbatim; key fields and suggested cases gone")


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
    check_scroll_nesting(files)
    check_try_around_composable(files)
    check_enum_when_exhaustive()
    check_assistant_mandated_copy()
    check_secrets_input_safety()
    check_duplicate_imports(files)
    check_assistant_isolation(files)

    if problems:
        print(f"API AUDIT FAILED ({len(problems)} problems)")
        for p in problems[:40]:
            print("  " + p)
        return 1
    print("API AUDIT PASSED (opt-in + icons)")
    return 0


if __name__ == "__main__":
    sys.exit(main())