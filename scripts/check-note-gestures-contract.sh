#!/bin/sh
# Source wiring checks complement the JVM gesture tests; full UI needs Android.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
FILE="$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
CORE="$ROOT/core-score/src/main/kotlin/org/partituras/core/ScorePitchDrag.kt"
test -f "$CORE"
test -f "$ROOT/core-score/src/test/kotlin/org/partituras/core/ScorePitchDragTest.kt"
grep -Fq 'fun resumeWritingAtEnd()' "$FILE"
grep -Fq 'focusedMeasure = null' "$FILE"
grep -Fq 'insertionGap = null' "$FILE"
grep -Fq 'Text("Escribir al final"' "$FILE"
grep -Fq 'fun holdNoteForDynamics' "$FILE"
grep -Fq 'onLongPress = { screenPoint ->' "$FILE"
grep -Fq 'fun finishPitchDrag' "$FILE"
grep -Fq 'ScorePitchDrag.preview(original, distance, perSemitone, key)' "$FILE"
grep -Fq 'awaitVerticalTouchSlopOrCancellation(down.id)' "$FILE"
grep -Fq 'val completed = verticalDrag(startDrag.id)' "$FILE"
grep -Fq 'if (completed && moved != null && moved != original)' "$FILE"
grep -Fq 'pitchDragPreview?.let { preview ->' "$FILE"
if grep -Fq 'if (tapped is ScoreEvent.Note) showQuickDynamics = true' "$FILE"; then
  echo 'Short tap unexpectedly opens dynamics' >&2
  exit 1
fi
grep -Fq 'onPitchDrag = { staffId, voice, eventId, pitchIndex, written ->' "$FILE"
grep -Fq 'onPitchDrag = { voice, eventId, pitchIndex, written ->' "$FILE"
grep -Fq 'contentDescription = "Escribir al final de la partitura"' "$FILE"
for lang in values values-en values-fr values-de values-it values-pt; do
  grep -Fq 'name="info_instructions_body_2"' "$ROOT/app/src/main/res/$lang/strings.xml"
done
echo 'Note gesture routing / focus release / help resources: PASS (static, not APK)'
