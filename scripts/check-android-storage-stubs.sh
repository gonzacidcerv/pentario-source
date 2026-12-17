#!/bin/sh
# Validate actual LocalScoresStore source against isolated simulated Android I/O.
# Android SDK, org.json and real AtomicFile implementation are not exercised here.
set -eu
export JAVA_OPTS="${JAVA_OPTS:--Xms256m -Xmx1536m}"
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEMP=$(mktemp -d)
trap 'rm -rf "$TEMP"' EXIT
kotlinc -Xuse-k2 "$ROOT"/core-score/src/main/kotlin/org/partituras/core/*.kt \
    -jvm-target 17 -d "$TEMP/core.jar"
kotlinc -Xuse-k2 -classpath "$TEMP/core.jar" \
    "$ROOT"/scripts/android_storage_stubs/*.kt \
    "$ROOT"/app/src/main/java/org/partituras/app/data/LocalScoresStore.kt \
    -jvm-target 17 -d "$TEMP/storage-test.jar"
kotlin -classpath "$TEMP/core.jar:$TEMP/storage-test.jar" org.partituras.app.data.SmokeKt
