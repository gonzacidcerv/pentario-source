#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
command -v kotlinc >/dev/null || { echo 'Install Kotlin CLI before running this offline check.' >&2; exit 2; }
command -v javac >/dev/null || { echo 'Install JDK 17+ before running this offline check.' >&2; exit 2; }
# Kotlin CLI defaults to only 256 MB; the entire regression suite needs more.
export JAVA_OPTS="${JAVA_OPTS:--Xms256m -Xmx1536m}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
javac -d "$work" scripts/local_junit/*.java
# Compile the unchanged core and its tests in one pass to avoid duplicate work.
kotlinc -Xuse-k2 -classpath "$work" \
  core-score/src/main/kotlin/org/partituras/core/*.kt \
  core-score/src/test/kotlin/org/partituras/core/*.kt \
  -jvm-target 17 -d "$work/core-tests.jar"
classes=()
for file in core-score/src/test/kotlin/org/partituras/core/*Test.kt; do
  classes+=("org.partituras.core.$(basename "$file" .kt)")
done
kotlin -classpath "$work/core-tests.jar:$work" org.pentario.local.Runner "${classes[@]}"
