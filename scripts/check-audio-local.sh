#!/usr/bin/env bash
# Fast offline audio-only correctness suite. Does not use Android SDK or GitHub.
set -euo pipefail
cd "$(dirname "$0")/.."
command -v kotlinc >/dev/null
command -v kotlin >/dev/null
command -v javac >/dev/null
export JAVA_OPTS="${JAVA_OPTS:--Xms128m -Xmx768m}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
javac -d "$work" scripts/local_junit/*.java
kotlinc -Xuse-k2 -classpath "$work" \
  scripts/audio_benchmark/PlaybackStub.kt \
  core-score/src/main/kotlin/org/partituras/core/InstrumentTimbres.kt \
  core-score/src/main/kotlin/org/partituras/core/ScorePcmSynth.kt \
  core-score/src/main/kotlin/org/partituras/core/SampledPcmBank.kt \
  core-score/src/test/kotlin/org/partituras/core/ScorePcmSynthTest.kt \
  core-score/src/test/kotlin/org/partituras/core/SampledPcmBankTest.kt \
  -jvm-target 17 -d "$work/audio-tests.jar"
kotlin -classpath "$work/audio-tests.jar:$work" \
  org.pentario.local.Runner org.partituras.core.ScorePcmSynthTest \
  org.partituras.core.SampledPcmBankTest
