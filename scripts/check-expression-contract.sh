#!/bin/sh
# v0.25 expression contract; not a substitute for Android compilation.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$ROOT"
require() { grep -Fq "$2" "$1" || { echo "Missing $2 in $1" >&2; exit 1; }; }
require core-score/src/main/kotlin/org/partituras/core/ScoreModel.kt 'enum class NoteArticulation'
require core-score/src/main/kotlin/org/partituras/core/ScoreModel.kt 'enum class DynamicMark'
require core-score/src/main/kotlin/org/partituras/core/ScoreExpression.kt 'data class ChangeNoteExpression('
require core-score/src/main/kotlin/org/partituras/core/ScorePlayback.kt 'ScoreExpression.velocity('
require core-score/src/main/kotlin/org/partituras/core/MidiExporter.kt 'span.velocity'
require core-score/src/main/kotlin/org/partituras/core/MusicXmlExporter.kt '<articulations>'
require core-score/src/main/kotlin/org/partituras/core/MusicXmlImporter.kt 'pendingDynamics'
require app/src/main/java/org/partituras/app/data/ScoreJson.kt 'put("articulations"'
require app/src/main/java/org/partituras/app/ui/MusicEditor.kt 'ExpressionDialog('
require app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt 'event.articulations'
require core-score/src/main/kotlin/org/partituras/core/ScorePcmSynth.kt 'expressiveVelocityGain(p.velocity)'
require core-score/src/main/kotlin/org/partituras/core/ScorePcmSynth.kt 'velocity.coerceIn(1, 127)'
require app/src/main/java/org/partituras/app/audio/OfflinePiano.kt 'synth.render(buffer, count, outputGain)'
echo 'PENTARIO 0.26.0 expression contract: OK'
