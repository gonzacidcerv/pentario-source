#!/bin/sh
# Validate responsive viewport + all seven chromatic octaves without Android SDK.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEMP=$(mktemp -d)
trap 'rm -rf "$TEMP"' EXIT
javac -d "$TEMP" "$ROOT"/scripts/local_junit/*.java
kotlinc -jvm-target 17 -classpath "$TEMP" \
    "$ROOT/app/src/main/java/org/partituras/app/ui/EditorViewport.kt" \
    "$ROOT/app/src/main/java/org/partituras/app/ui/StaffCanvasViewport.kt" \
    "$ROOT/app/src/test/java/org/partituras/app/ui/EditorViewportTest.kt" \
    "$ROOT/app/src/test/java/org/partituras/app/ui/StaffCanvasViewportTest.kt" \
    -d "$TEMP/editor-viewport-tests.jar"
kotlin -classpath "$TEMP/editor-viewport-tests.jar:$TEMP" \
    org.pentario.local.Runner org.partituras.app.ui.EditorViewportTest org.partituras.app.ui.StaffCanvasViewportTest
