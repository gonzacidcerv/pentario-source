#!/bin/sh
# Syntax/runtime geometry test: compiles the ACTUAL PdfScoreExporter.kt against
# simulated Android graphics and emits an SVG for optional visual inspection.
# This is not a real Android SDK or PDF renderer.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
kotlinc -Xuse-k2 "$ROOT"/core-score/src/main/kotlin/org/partituras/core/*.kt \
    -jvm-target 17 -d "$WORK/core.jar"
kotlinc -Xuse-k2 -classpath "$WORK/core.jar" \
    "$ROOT"/scripts/android_pdf_stubs/*.kt \
    "$ROOT"/app/src/main/java/org/partituras/app/notation/ScoreGlyphs.kt \
    "$ROOT"/app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt \
    -jvm-target 17 -d "$WORK/pdf-preview.jar"
kotlin -classpath "$WORK/core.jar:$WORK/pdf-preview.jar" org.pentario.local.SmokeKt "${1:-$WORK/preview.svg}"
