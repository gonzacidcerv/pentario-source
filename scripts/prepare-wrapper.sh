#!/bin/sh
# Fetch the official Gradle 8.13 Wrapper JAR and verify its published SHA-256.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
DEST="$ROOT/gradle/wrapper/gradle-wrapper.jar"
EXPECTED=81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f
URL=https://raw.githubusercontent.com/gradle/gradle/v8.13.0/gradle/wrapper/gradle-wrapper.jar

checksum() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | cut -d ' ' -f 1
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$1" | cut -d ' ' -f 1
  else
    echo 'SHA-256 tool unavailable' >&2
    exit 1
  fi
}

if [ -f "$DEST" ] && [ "$(checksum "$DEST")" = "$EXPECTED" ]; then
  exit 0
fi
TMP="$DEST.tmp.$$"
trap 'rm -f "$TMP"' EXIT HUP INT TERM
if command -v curl >/dev/null 2>&1; then
  curl --fail --location --retry 3 --silent --show-error --output "$TMP" "$URL"
elif command -v wget >/dev/null 2>&1; then
  wget --quiet --output-document="$TMP" "$URL"
else
  echo 'curl or wget is needed to retrieve the verified official wrapper JAR' >&2
  exit 1
fi
ACTUAL=$(checksum "$TMP")
if [ "$ACTUAL" != "$EXPECTED" ]; then
  echo "Invalid Gradle Wrapper hash: $ACTUAL" >&2
  exit 1
fi
mv -f "$TMP" "$DEST"
echo 'Official Gradle 8.13 wrapper JAR downloaded and SHA-256 verified.'
