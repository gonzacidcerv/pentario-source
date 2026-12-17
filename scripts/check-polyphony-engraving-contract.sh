#!/bin/sh
# Fail fast if either renderer drifts away from the shared rest/tie plans.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
CORE="$ROOT/core-score/src/main/kotlin/org/partituras/core/NotationPolyphonyEngraving.kt"
UI="$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
PDF="$ROOT/app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt"
GLYPHS="$ROOT/app/src/main/java/org/partituras/app/notation/ScoreGlyphs.kt"
test -f "$CORE"
test -f "$ROOT/core-score/src/test/kotlin/org/partituras/core/NotationPolyphonyEngravingTest.kt"
for path in "$UI" "$PDF"; do
  grep -Fq 'NotationPolyphonyEngraving.restYSpaces' "$path"
  grep -Fq 'NotationPolyphonyEngraving.tieOffsetSpaces' "$path"
  grep -Fq 'ScoreGlyphs.drawRest' "$path"
done
grep -Fq 'fun drawRest(' "$GLYPHS"
grep -Fq 'fun restYSpaces(' "$CORE"
grep -Fq 'fun tieOffsetSpaces(' "$CORE"
echo 'Polyphonic rests/tie clearance: shared core and vector glyphs in UI + PDF'
