#!/usr/bin/env bash
# Rebuilds the headless verification toolchain into .cache/ (gitignored — ~170 MB of binaries).
#
# The tests need a JVM plus a Kotlin compiler. Both are pulled from public distribution points;
# nothing here is added to the Android build (Gradle is untouched, zero new app dependencies).
#
#   ./verification/fetch_toolchain.sh
#
# After it finishes, run: ./verification/run_all_checks.sh
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
mkdir -p .cache/tools .cache/jdk

# 1) JVM (Temurin/JBR 17+) — any local JDK 17 works too: export JAVA=/path/to/java
if [ ! -x .cache/jdk/java-runtime/bin/java ]; then
  echo "== fetching a JDK into .cache/jdk =="
  python3 -m pip install --quiet --target .cache/jdk jdk4py
  cp -r .cache/jdk/jdk4py/java-runtime .cache/jdk/java-runtime
fi

# 2) Kotlin compiler — ships inside the Kotlin Jupyter kernel jar.
if [ ! -f .cache/tools/kj/run_kotlin_kernel/jars/kotlin-jupyter-kernel-0.19.0-944-all.jar ]; then
  echo "== fetching the Kotlin kernel (contains K2JVMCompiler) =="
  python3 -m pip download --quiet --no-deps --dest .cache/tools kotlin-jupyter-kernel==0.19.0.944
  python3 - <<'PY'
import glob, zipfile
wheel = glob.glob('.cache/tools/kotlin_jupyter_kernel-*.whl')[0]
with zipfile.ZipFile(wheel) as z:
    z.extractall('.cache/tools')
print("extracted", wheel)
PY
fi

# 3) The suite reads the compiler from .cache/tools/kj/... while the wheel extracts into
#    .cache/tools/run_kotlin_kernel. Locally that was papered over with an ad-hoc symlink that was never
#    committed, so a clean runner — i.e. CI — had the jar and still reported "Toolchain missing".
#    The alias is created here, which is the only place that knows where the wheel landed.
if [ -d .cache/tools/run_kotlin_kernel ] && [ ! -e .cache/tools/kj ]; then
  ln -s . .cache/tools/kj
fi

echo "toolchain ready:"
.cache/jdk/java-runtime/bin/java -version 2>&1 | head -1
echo "next: ./verification/run_all_checks.sh"
