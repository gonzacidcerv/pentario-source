#!/bin/sh
# Both drawing backends and touch hit-testing must share the same pure layout.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
CORE="$ROOT/core-score/src/main/kotlin/org/partituras/core/NotationChordEngraving.kt"
UI="$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
PDF="$ROOT/app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt"
test -f "$CORE"
grep -Fq 'NotationChordEngraving.layout' "$UI"
grep -Fq 'NotationChordEngraving.layout' "$PDF"
grep -Fq 'NotationChordEngraving.sharedUnisonIdsForNotes' "$UI"
grep -Fq 'NotationChordEngraving.sharedUnisonIds' "$PDF"
grep -Fq 'NotationChordEngraving.accidentalColumnsNeeded' "$PDF"
grep -Fq 'NotationChordEngraving.accidentalColumnsNeeded' "$ROOT/core-score/src/main/kotlin/org/partituras/core/ScorePrintLayout.kt"
grep -Fq 'chordHeadDx(event.pitches, index,' "$UI"
echo 'Chord layouts/voice offsets/accidental spacing: editor and PDF use shared core'
