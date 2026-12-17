#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEMP=$(mktemp -d)
trap 'rm -rf "$TEMP"' EXIT
kotlinc "$ROOT/app/src/main/java/org/partituras/app/updates/UpdateFeedRules.kt" \
    "$ROOT/scripts/update_stubs/Smoke.kt" -d "$TEMP/update-tests.jar"
kotlin -classpath "$TEMP/update-tests.jar" org.partituras.app.updates.SmokeKt
