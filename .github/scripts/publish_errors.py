"""Turns a Gradle build log into GitHub check annotations (they are readable via the API even
when the raw log lives on storage the dev box cannot reach)."""
import re
import pathlib
import sys

log = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "build.log")
txt = log.read_text(errors="replace")

seen = 0
for line in txt.splitlines():
    m = re.match(r"^\s*e: (?:file://)?(?P<f>[^:\s]+):(?P<l>\d+):(?P<c>\d+) (?P<m>.*)$", line)
    if m and seen < 40:
        path = m["f"].replace("/home/runner/work/", "")
        parts = path.split("/", 2)
        rel = parts[2] if len(parts) == 3 else path
        print("::error file=%s,line=%s::%s" % (rel, m["l"], m["m"].replace("\n", " ")[:800]))
        seen += 1

for line in txt.splitlines():
    s = line.strip()
    if s.startswith("FAILURE:") or "Execution failed for task" in s or "What went wrong" in s:
        print("::error file=.github/workflows/diag-compile.yml,line=1::%s" % s[:800])

if seen == 0:
    print("::notice::no Kotlin 'e:' lines found")
print("TOTAL_KOTLIN_ERRORS=%d" % seen)
