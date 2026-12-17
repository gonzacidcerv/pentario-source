#!/usr/bin/env bash
# Offline audio-driver smoke test: Kotlin + fake Android media API; no SDK/APK.
set -euo pipefail
cd "$(dirname "$0")/.."
command -v kotlinc >/dev/null
command -v kotlin >/dev/null
compiler_lib="$(dirname "$(readlink -f "$(command -v kotlinc)")")/../lib"
coroutines="$compiler_lib/kotlinx-coroutines-core-jvm.jar"
[ -f "$coroutines" ] || { echo 'Missing Kotlin coroutines CLI jar' >&2; exit 2; }
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export JAVA_OPTS="${JAVA_OPTS:--Xms128m -Xmx768m}"
kotlinc -Xuse-k2 -classpath "$coroutines" \
  scripts/audio_benchmark/PlaybackStub.kt \
  core-score/src/main/kotlin/org/partituras/core/InstrumentTimbres.kt \
  core-score/src/main/kotlin/org/partituras/core/ScorePcmSynth.kt \
  core-score/src/main/kotlin/org/partituras/core/SampledPcmBank.kt \
  core-score/src/main/kotlin/org/partituras/core/PlaybackProgressGate.kt \
  app/src/main/java/org/partituras/app/audio/OfflinePiano.kt \
  scripts/android_audio_stubs/AndroidMedia.kt \
  scripts/android_audio_stubs/Smoke.kt \
  -jvm-target 17 -d "$work/audio-smoke.jar"
kotlin -classpath "$coroutines:$work/audio-smoke.jar" org.partituras.audio.smoke.SmokeKt
