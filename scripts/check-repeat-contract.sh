#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$ROOT"
test -f core-score/src/main/kotlin/org/partituras/core/ScoreRepeats.kt
test -f core-score/src/main/kotlin/org/partituras/core/ScoreContextEditing.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScoreRepeatsAndContextTest.kt
grep -Fq 'ScoreRepeats.playOrder(score)' core-score/src/main/kotlin/org/partituras/core/ScorePlayback.kt
grep -Fq 'ScoreRepeats.playOrder(score)' core-score/src/main/kotlin/org/partituras/core/MidiExporter.kt
grep -Fq 'ScoreRepeats.markAt' app/src/main/java/org/partituras/app/ui/MusicEditor.kt
grep -Fq 'score.repeats' app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt
grep -Fq 'upsertRepeat' app/src/main/java/org/partituras/app/ScoreViewModel.kt
grep -Fq 'score.repeats' app/src/main/java/org/partituras/app/data/ScoreJson.kt
grep -Fq 'clefChanges' app/src/main/java/org/partituras/app/data/ScoreJson.kt
grep -Fq 'outputGain' app/src/main/java/org/partituras/app/audio/OfflinePiano.kt
# The exact current version is checked centrally in verify-project.sh.
grep -Eq 'versionName = "[0-9]+\.[0-9]+\.[0-9]+"' app/build.gradle.kts
grep -Fq 'uses: android-actions/setup-android@v4' .github/workflows/android.yml
echo 'PENTARIO repeat/context/volume source contract: OK'
