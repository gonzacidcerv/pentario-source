#!/bin/sh
# Offline source contract. Kotlin JVM and actual Android build must still run separately.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$ROOT"
require() { grep -Fq "$2" "$1" || { echo "Missing $2 in $1" >&2; exit 1; }; }
require core-score/src/main/kotlin/org/partituras/core/ScoreModel.kt 'val pickupLength: Fraction? = null'
require core-score/src/main/kotlin/org/partituras/core/ScoreEditing.kt 'fun layoutMeterAt('
require core-score/src/main/kotlin/org/partituras/core/ScorePlayback.kt 'data class MetronomeClick('
require core-score/src/main/kotlin/org/partituras/core/ScorePlayback.kt 'fun firstVisitSeconds('
require core-score/src/main/kotlin/org/partituras/core/ScorePlayback.kt 'fun secondsAt('
require core-score/src/main/kotlin/org/partituras/core/InstrumentTimbres.kt 'enum class TimbreFamily'
require core-score/src/main/kotlin/org/partituras/core/ScoreParts.kt 'data class SetPartTimbre('
require core-score/src/main/kotlin/org/partituras/core/ScoreContextEditing.kt 'data class ChangePickupLength('
require core-score/src/main/kotlin/org/partituras/core/MusicXmlExporter.kt 'implicit ='
require app/src/main/java/org/partituras/app/ScoreViewModel.kt 'fun playFromPosition('
require app/src/main/java/org/partituras/app/ScoreViewModel.kt 'fun setMetronomeEnabled('
require app/src/main/java/org/partituras/app/ScoreViewModel.kt 'fun setLoopRange('
require app/src/main/java/org/partituras/app/ScoreViewModel.kt 'fun setPartTimbre('
require core-score/src/main/kotlin/org/partituras/core/ScorePcmSynth.kt 'plan.clicks.map'
require core-score/src/main/kotlin/org/partituras/core/ScorePcmSynth.kt 'InstrumentTimbres.patch'
require app/src/main/java/org/partituras/app/ui/MusicEditor.kt 'InstrumentTimbrePicker.options(part.instrument)'
require app/src/main/java/org/partituras/app/ScoreViewModel.kt 'fun previewTimbre('
require app/src/main/java/org/partituras/app/ui/MusicEditor.kt 'PickupEditorDialog('
require app/src/main/java/org/partituras/app/ui/MusicEditor.kt 'PartTimbreDialog('
require app/src/main/java/org/partituras/app/ui/MusicEditor.kt 'Bucle de ensayo'
require app/src/main/java/org/partituras/app/ui/MusicEditor.kt 'Metrónomo'
require app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt 'layoutMeterAt('
require core-score/src/main/kotlin/org/partituras/core/ScoreValidation.kt '(pickup.denominator * 4L).countOneBits() == 1'
printf '%s\n' 'Pickup / rehearsal transport / timbre source contracts: OK'
