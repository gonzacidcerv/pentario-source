#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
export JAVA_OPTS="${JAVA_OPTS:--Xms256m -Xmx1000m}"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
kotlinc -Xuse-k2 \
  scripts/audio_benchmark/PlaybackStub.kt \
  core-score/src/main/kotlin/org/partituras/core/InstrumentTimbres.kt \
  core-score/src/main/kotlin/org/partituras/core/SampledPcmBank.kt \
  core-score/src/main/kotlin/org/partituras/core/ScorePcmSynth.kt \
  scripts/audio_benchmark/SampledPerf.kt \
  -jvm-target 17 -d "$work/bench.jar"
kotlin -classpath "$work/bench.jar" org.partituras.core.SampledPerfKt
