#!/bin/sh
# Offline regression check for extension imports required by Jetpack Compose scrolling.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
find "$ROOT/app/src/main/java" -name '*.kt' -type f | while IFS= read -r file; do
    if grep -Fq '.verticalScroll(' "$file"; then
        grep -Fxq 'import androidx.compose.foundation.verticalScroll' "$file" || {
            echo "Missing androidx.compose.foundation.verticalScroll import: $file" >&2
            exit 1
        }
    fi
    if grep -Fq '.horizontalScroll(' "$file"; then
        grep -Fxq 'import androidx.compose.foundation.horizontalScroll' "$file" || {
            echo "Missing androidx.compose.foundation.horizontalScroll import: $file" >&2
            exit 1
        }
    fi
done
printf '%s\n' 'Compose scroll imports: OK'
