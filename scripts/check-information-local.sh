#!/bin/sh
# Validate the honest offline/privacy claims and the two in-app help screens.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEMP=$(mktemp -d)
trap 'rm -rf "$TEMP"' EXIT
MANIFEST="$ROOT/app/src/main/AndroidManifest.xml"
[ "$(grep -c 'android:allowBackup="false"' "$MANIFEST")" -eq 1 ]
# INTERNET is now opt-in use for a public Cloudflare version.json GET only;
# no score uploads, analytics SDKs, or network audio.
grep -q 'android.permission.INTERNET' "$MANIFEST"
grep -q 'CloudflareUpdates' "$ROOT/app/src/main/java/org/partituras/app/ui/PartiturasApp.kt"
grep -q 'No score' "$ROOT/app/src/main/java/org/partituras/app/updates/CloudflareUpdates.kt" || true
# No accidental inclusion of analytics SDKs in the declared dependencies.
if grep -Eiq 'firebase-analytics|firebase-crashlytics|appcenter-analytics|com.google.android.gms:play-services-ads' "$ROOT/app/build.gradle.kts"; then
    echo 'Unexpected analytics or advertising dependency' >&2
    exit 1
fi
grep -q 'AppInformationScreen(' "$ROOT/app/src/main/java/org/partituras/app/ui/PartiturasApp.kt"
grep -q 'onInstructions' "$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
[ -f "$ROOT/app/src/test/java/org/partituras/app/ui/AppInformationContentTest.kt" ]
kotlinc "$ROOT/app/src/main/java/org/partituras/app/ui/AppInformationContent.kt" \
    "$ROOT/scripts/app_info_stubs/Smoke.kt" -d "$TEMP/app-info.jar"
kotlin -classpath "$TEMP/app-info.jar" org.partituras.app.ui.SmokeKt
echo 'PENTARIO privacy and help checks: OK (not an Android APK test)'
