#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
CORE="$ROOT/core-score/src/main/kotlin/org/partituras/core/ScoreTranspose.kt"
UI="$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
TESTS="$ROOT/core-score/src/test/kotlin/org/partituras/core/ScorePartialTransposeTest.kt"
grep -Fq 'private fun applyPartial(' "$CORE"
grep -Fq 'ScoreSelection.copy(score, scope.eventIds)' "$CORE"
grep -Fq 'ScoreValidator.requireValid(result)' "$CORE"
grep -Fq 'Transponer selección' "$UI"
grep -Fq 'TransposeScope.Parts(setOf(selectedPartId))' "$UI"
grep -Fq 'TransposeScope.Selection(selectedEventIds)' "$UI"
grep -Fq 'fun t23SelectOneNoteWithinMeasureLeavesOtherNotesAndKeyUntouched' "$TESTS"
grep -Fq 'fun completeTieChainTransposesTogetherAcrossBarline' "$TESTS"
if grep -R -F -q 'android-actions/setup-android@v3' "$ROOT/.github" 2>/dev/null; then
  echo 'Prohibido setup-android@v3' >&2
  exit 1
fi
grep -Fq 'android-actions/setup-android@v4' "$ROOT/.github/workflows/android.yml"
echo 'PENTARIO 0.20.0 transposicion parcial: contrato e integracion presentes (no es compilacion Android)'
