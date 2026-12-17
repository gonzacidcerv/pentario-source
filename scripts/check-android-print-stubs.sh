#!/bin/sh
# Offline Kotlin syntax/contract smoke. Not an Android SDK build.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
command -v kotlinc >/dev/null
command -v kotlin >/dev/null
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
kotlinc "$ROOT"/scripts/android_print_stubs/*.kt \
    "$ROOT"/app/src/main/java/org/partituras/app/pdf/PdfAndroidPrinter.kt \
    -jvm-target 17 -d "$WORK/print-stubs.jar"
kotlin -classpath "$WORK/print-stubs.jar" org.partituras.local.SmokeKt
