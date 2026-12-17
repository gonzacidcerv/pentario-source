#!/bin/sh
# Offline JVM microbenchmark; does not compile or run Android/Gradle.
# Compare only repeated runs on the same host. This is not a measurement of
# AudioTrack underruns, phone CPU, battery, or audible latency.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
command -v kotlinc >/dev/null
command -v kotlin >/dev/null
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
kotlinc -Xuse-k2 \
  "$ROOT/scripts/audio_benchmark/PlaybackStub.kt" \
  "$ROOT/scripts/audio_benchmark/AudioPerf.kt" \
  "$ROOT/core-score/src/main/kotlin/org/partituras/core/InstrumentTimbres.kt" \
  "$ROOT/core-score/src/main/kotlin/org/partituras/core/ScorePcmSynth.kt" \
  -d "$TMP/audio-bench.jar"
kotlin -classpath "$TMP/audio-bench.jar" org.partituras.core.AudioPerfKt
