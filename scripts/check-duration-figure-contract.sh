#!/bin/sh
# Structural guard for small screen music figure controls. The app code must
# keep 48dp touch targets and accessible names without relying on glyph fonts.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
chip="$ROOT/app/src/main/java/org/partituras/app/ui/DurationFigureChip.kt"
editor="$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
model="$ROOT/core-score/src/main/kotlin/org/partituras/core/DurationPaletteSelection.kt"
test "$model" && test "$chip"
grep -q 'minWidth = 54.dp, minHeight = 48.dp' "$chip"
grep -q 'contentDescription = label' "$chip"
grep -q 'Canvas(' "$chip"
grep -q 'DurationFigureChip(' "$editor"
grep -q 'DurationPaletteSelection.toggleTriplet' "$editor"
grep -q 'DurationPaletteSelection.chooseFigure' "$editor"
grep -q 'DurationPaletteSelectionTest' "$ROOT/core-score/src/test/kotlin/org/partituras/core/DurationPaletteSelectionTest.kt"
echo 'PENTARIO notation toolbar: 48dp targets / vector figures / accessible names OK (code-level guard)'
