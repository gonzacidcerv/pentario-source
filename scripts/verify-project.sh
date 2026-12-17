#!/bin/sh
# Non-network project checks before delivering PENTARIO.zip.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$ROOT"
test -f settings.gradle.kts
test -f app/src/main/java/org/partituras/app/ui/MusicEditor.kt
test -f core-score/src/main/kotlin/org/partituras/core/NotationBeams.kt
test -f core-score/src/main/kotlin/org/partituras/core/ScoreSystems.kt
test -f core-score/src/main/kotlin/org/partituras/core/ScoreClipboard.kt
test -f core-score/src/main/kotlin/org/partituras/core/MusicXmlExporter.kt
test -f core-score/src/main/kotlin/org/partituras/core/MusicXmlImporter.kt
test -f core-score/src/test/kotlin/org/partituras/core/MusicXmlImporterTest.kt
test -f core-score/src/main/kotlin/org/partituras/core/NotationSpacing.kt
test -f core-score/src/main/kotlin/org/partituras/core/ScorePrintLayout.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScorePrintLayoutTest.kt
test -f app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt
test -f app/src/main/java/org/partituras/app/notation/ScoreGlyphs.kt
test -f core-score/src/main/kotlin/org/partituras/core/NotationChordEngraving.kt
test -f core-score/src/main/kotlin/org/partituras/core/NotationPolyphonyEngraving.kt
test -f core-score/src/test/kotlin/org/partituras/core/NotationChordEngravingTest.kt
test -f core-score/src/main/kotlin/org/partituras/core/ScoreEditorNavigation.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScoreEditorNavigationTest.kt
grep -q 'uses: android-actions/setup-android@v4' .github/workflows/android.yml
if grep -R -F -q 'android-actions/setup-android@v3' .github 2>/dev/null; then
  echo 'Forbidden setup-android@v3 in workflow' >&2
  exit 1
fi
grep -q 'versionCode = 95' app/build.gradle.kts
grep -q 'versionName = "1.1.7"' app/build.gradle.kts
grep -q 'applicationId = "org.partituras.app"' app/build.gradle.kts
test -f core-score/src/main/kotlin/org/partituras/core/InstrumentTimbres.kt
test -f core-score/src/test/kotlin/org/partituras/core/PlaybackTransportAndPickupTest.kt
test -f core-score/src/main/kotlin/org/partituras/core/ScoreExpression.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScoreExpressionTest.kt
bash scripts/check-expression-contract.sh
test -f core-score/src/main/kotlin/org/partituras/core/ScorePrintPreview.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScorePrintPreviewTest.kt
test -f app/src/main/java/org/partituras/app/pdf/PdfAndroidPrinter.kt
bash scripts/check-compose-imports.sh
bash scripts/check-engraving-contract.sh
bash scripts/check-polyphony-engraving-contract.sh
grep -q 'PdfExportDialog' app/src/main/java/org/partituras/app/ui/PartiturasApp.kt
grep -q 'MusicXmlImportDialog' app/src/main/java/org/partituras/app/ui/PartiturasApp.kt
grep -q 'name="app_name">PENTARIO' app/src/main/res/values/strings.xml
grep -q 'Otra idea de Gonza para un mundo libre y sin anuncios' app/src/main/res/values/strings.xml
grep -q 'const val NATIVE_SCORE_SCHEMA_VERSION = 1' core-score/src/main/kotlin/org/partituras/core/ScoreModel.kt
test -f core-score/src/main/kotlin/org/partituras/core/ScorePrintContext.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScorePrintContextTest.kt
test -f scripts/check-android-pdf-renderer-stubs.sh
grep -Fq 'LocalConfiguration.current.screenWidthDp < 600' app/src/main/java/org/partituras/app/ui/MusicEditor.kt
grep -Fq 'EditorViewport.forWindow' app/src/main/java/org/partituras/app/ui/MusicEditor.kt
grep -Fq 'PianoViewport.OCTAVES' app/src/main/java/org/partituras/app/ui/MusicEditor.kt
grep -Fq 'ScorePrintContext.geometry(' app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt
grep -Fq 'ScoreGlyphs.drawClef(' app/src/main/java/org/partituras/app/ui/MusicEditor.kt
grep -Fq 'ScoreGlyphs.drawClef(' app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt
grep -q 'ScoreEditorNavigation.horizontalTarget' app/src/main/java/org/partituras/app/ui/MusicEditor.kt
grep -q 'ScoreEditorNavigation.measureNeedsReveal' app/src/main/java/org/partituras/app/ui/MusicEditor.kt
bash scripts/check-accidentals-and-clefs.sh
test -f core-score/src/test/kotlin/org/partituras/core/NotationAccidentalEngravingTest.kt
bash scripts/check-partial-transpose-contract.sh
bash scripts/check-editor-zoom-contract.sh
bash scripts/check-touch-entry-contract.sh
bash scripts/check-repeat-contract.sh
bash scripts/check-transport-contract.sh
bash scripts/check-mxl-contract.sh
bash scripts/check-library-backup-contract.sh
bash scripts/check-duration-figure-contract.sh
test -f core-score/src/main/kotlin/org/partituras/core/ScoreTieEditing.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScoreTieEditingTest.kt
test -f core-score/src/main/kotlin/org/partituras/core/NotationTuplets.kt
test -f core-score/src/test/kotlin/org/partituras/core/NotationTupletsTest.kt
test -f core-score/src/main/kotlin/org/partituras/core/BoundedStreams.kt
grep -q 'exportMusicXmlCompressed' app/src/main/java/org/partituras/app/ScoreViewModel.kt
test -f core-score/src/main/kotlin/org/partituras/core/ScoreRecovery.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScoreRecoveryTest.kt
test -f scripts/check-android-storage-stubs.sh
grep -q 'ScoreRecovery.read(' app/src/main/java/org/partituras/app/data/LocalScoresStore.kt
grep -q 'PlaybackProgressGate(' app/src/main/java/org/partituras/app/audio/OfflinePiano.kt
# User requests manual-only builds to conserve GitHub Actions minutes.
grep -q 'workflow_dispatch:' .github/workflows/android.yml
if grep -Eq '^  push:' .github/workflows/android.yml; then
  echo 'Automatic push-triggered Android builds are forbidden' >&2
  exit 1
fi
grep -q 'PENTARIO-v1.1.7-debug' .github/workflows/android.yml
grep -q 'onExportMxl' app/src/main/java/org/partituras/app/ui/MusicEditor.kt
test -f core-score/src/main/kotlin/org/partituras/core/ScorePcmSynth.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScorePcmSynthTest.kt
test -f scripts/check-android-audio-stubs.sh
grep -q 'toggleTieWithNext' app/src/main/java/org/partituras/app/ScoreViewModel.kt
grep -q 'appendTiedContinuation' app/src/main/java/org/partituras/app/ScoreViewModel.kt
grep -q 'AppendTiedContinuation' core-score/src/main/kotlin/org/partituras/core/ScoreTieEditing.kt
grep -q 'canAppendTiedNote' app/src/main/java/org/partituras/app/ui/MusicEditor.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScoreTieContinuationTest.kt
test -f core-score/src/test/kotlin/org/partituras/core/ScoreTieInteroperabilityTest.kt
grep -q 'ScoreGlyphs.drawAccidental' app/src/main/java/org/partituras/app/pdf/PdfScoreExporter.kt
test -f core-score/src/main/kotlin/org/partituras/core/InstrumentAudition.kt
test -f core-score/src/test/kotlin/org/partituras/core/InstrumentAuditionTest.kt
test -f core-score/src/main/kotlin/org/partituras/core/InstrumentTimbrePicker.kt
test -f core-score/src/test/kotlin/org/partituras/core/TimbrePickerTest.kt
bash scripts/check-timbre-picker-contract.sh
test -f core-score/src/main/kotlin/org/partituras/core/SampledPcmBank.kt
test -f core-score/src/test/kotlin/org/partituras/core/SampledPcmBankTest.kt
# No GPL-2 source/bank may be shipped in this new trial project.
test ! -f soundbank-source/TimGM6mb.sf2
test ! -f app/src/main/assets/soundbank/COPYING.GPL-2
test ! -f soundbank-source/COPYING.GPL-2
test -f app/src/main/assets/soundbank/LICENSE.FluidR3Mono-MIT.txt
test -f soundbank-source/LICENSE.FluidR3Mono-MIT.txt
test -f scripts/generate-sampled-bank.py
grep -q 'install -y --no-install-recommends' scripts/prepare-mit-samples.sh
test -f scripts/check-sampled-bank.py
if grep -q 'fluidr3mono-gm-soundfont=2.315-7' scripts/prepare-mit-samples.sh; then
  echo 'Fixed Ubuntu-24.04-only soundfont version is forbidden' >&2
  exit 1
fi
test -f scripts/prepare-mit-samples.sh
grep -q 'dependsOn(prepareSampleAsset)' app/build.gradle.kts
if [ "${PENTARIO_EXPECT_BANK:-0}" = 1 ]; then
  test -s app/src/main/assets/soundbank/pentario-samples-v1.psb
  test -s app/src/main/assets/soundbank/GENERATED_FROM.txt
  python3 scripts/check-sampled-bank.py
fi
if [ -e app/src/main/assets/soundbank/pentario-samples-v1.psb ]; then
  [ "$(wc -c < app/src/main/assets/soundbank/pentario-samples-v1.psb)" -lt 14680064 ]
fi
grep -q 'useRecordedSounds' app/src/main/java/org/partituras/app/ScoreViewModel.kt
grep -q 'onRecordedSoundsChange' app/src/main/java/org/partituras/app/ui/MusicEditor.kt
bash scripts/check-information-local.sh
echo 'PENTARIO 1.1.7 gestures/debug preflight: OK (Android build not executed)' 
# v0.77 release candidate: localized resources and safe Cloudflare update feed.
bash scripts/check-i18n-updates.sh
bash scripts/check-compose-text-forwarding.sh

# The production 1.0 APK is deliberately untouched by this debug redesign.
grep -Fq 'applicationIdSuffix = ".redesign"' app/build.gradle.kts
bash scripts/check-responsive-editor.sh
bash scripts/check-note-gestures-contract.sh
bash scripts/check-final-note-edit-contract.sh
