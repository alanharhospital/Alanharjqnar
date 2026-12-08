"""Turns a Gradle build log into GitHub check annotations (readable via API even when the
raw log lives on storage the dev box cannot reach)."""
import re
import pathlib
import sys

log = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "build.log")
txt = log.read_text(errors="replace")
lines = txt.splitlines()

seen = 0
for line in lines:
    m = re.match(r"^\s*e: (?:file://)?(?P<f>[^:\s]+):(?P<l>\d+):(?P<c>\d+) (?P<m>.*)$", line)
    if m and seen < 40:
        path = m["f"].replace("/home/runner/work/", "")
        parts = path.split("/", 2)
        rel = parts[2] if len(parts) == 3 else path
        print("::error file=%s,line=%s::%s" % (rel, m["l"], m["m"].replace("\n", " ")[:800]))
        seen += 1

# The "what went wrong" block usually holds the real cause (OOM, daemon crash, etc.)
for i, line in enumerate(lines):
    if "What went wrong" in line:
        for extra in lines[i:i + 12]:
            s = extra.strip()
            if s and s != "* What went wrong:":
                print("::error file=.github/workflows/diag-compile.yml,line=1::%s" % s[:800])
        break

# Anything that smells like a failure but is not a Kotlin warning.
for line in lines:
    s = line.strip()
    if re.search(r"(?i)\b(error|exception|OutOfMemory|Could not|failed to)\b", s) and not s.startswith("w:"):
        print("::error file=.github/workflows/diag-compile.yml,line=1::TAIL %s" % s[:600])

print("TOTAL_KOTLIN_ERRORS=%d" % seen)
