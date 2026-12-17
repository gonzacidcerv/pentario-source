#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
CORE="$ROOT/core-score/src/main/kotlin/org/partituras/core/NotationAccidentalEngraving.kt"
GLYPH="$ROOT/app/src/main/java/org/partituras/app/notation/ScoreGlyphs.kt"
UI="$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
PDF="$ROOT/app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt"
for path in "$UI" "$PDF"; do
  grep -Fq 'NotationAccidentalEngraving.plan' "$path"
  grep -Fq 'accidentalPlan.column(' "$path"
  grep -Fq 'ScoreGlyphs.drawClef(' "$path"
done
for name in 'Clef.TREBLE' 'Clef.BASS' 'Clef.ALTO'; do
  grep -Fq "$name" "$GLYPH"
done
grep -Fq 'fun planEvents(' "$CORE"
grep -Fq 'NotationAccidentalEngraving.plan(measure, key).maxColumns'   "$ROOT/core-score/src/main/kotlin/org/partituras/core/NotationChordEngraving.kt"
echo '0.19 accidental planner and 3 vector clefs: shared editor/PDF implementation OK'
