#!/bin/sh
# Parses ALL app Kotlin sources using Kotlin compiler PSI without requiring
# Android SDK. Checks syntax only, not unresolved symbols or Compose runtime.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
COMPILER="$(dirname "$(dirname "$(command -v kotlinc)")")/lib/kotlin-compiler.jar"
if [ ! -f "$COMPILER" ]; then
  COMPILER=/root/.sdkman/candidates/kotlin/current/lib/kotlin-compiler.jar
fi
[ -f "$COMPILER" ] || { echo 'Missing Kotlin compiler jar' >&2; exit 2; }
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
kotlinc -cp "$COMPILER" "$ROOT/scripts/PentarioKotlinParser.kt" -d "$TMP/parser.jar"
find "$ROOT/app/src/main/java" -name '*.kt' -print | sort > "$TMP/files.txt"
set --
while IFS= read -r path; do set -- "$@" "$path"; done < "$TMP/files.txt"
kotlin -classpath "$COMPILER:$TMP/parser.jar" PentarioKotlinParserKt "$@"
