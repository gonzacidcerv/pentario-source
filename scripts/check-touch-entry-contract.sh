#!/bin/sh
# Static contract: deliberate modes, safe core command, zoom-aware coordinates.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
UI="$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
CORE="$ROOT/core-score/src/main/kotlin/org/partituras/core/ScoreTouchEditing.kt"
test -f "$CORE"
test -f "$ROOT/core-score/src/test/kotlin/org/partituras/core/ScoreTouchEditingTest.kt"
grep -Fq 'Text("Escribir tocando")' "$UI"
grep -Fq 'Text("Arrastrar notas")' "$UI"
grep -Fq 'ScoreTouchEditing.at(' "$UI"
grep -Fq 'detectDragGestures(' "$UI"
grep -Fq 'ScoreSelection.range(score, startId, endId)' "$UI"
grep -Fq 'ScoreViewportZoom.logicalCoordinate(screenPoint.x, zoom)' "$UI"
grep -Fq 'InsertAtGap(measureNumber, touch.at' "$UI"
grep -Fq 'ScoreValidator.requireValid(trial)' "$UI"
grep -Fq 'horizontalScroll(staffScroll, enabled = !dragRangeMode)' "$UI"
grep -Fq 'horizontalScroll(sharedScroll, enabled = !dragRangeMode)' "$UI"
echo 'PENTARIO touch-write and drag-selection source contract: OK (real Android gestures pending)'
