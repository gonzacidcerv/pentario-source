#!/bin/sh
# Offline source contract for Zoom -> drawing -> hit-test -> scroll position.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
UI="$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
CORE="$ROOT/core-score/src/main/kotlin/org/partituras/core/ScoreViewportZoom.kt"
TEST="$ROOT/core-score/src/test/kotlin/org/partituras/core/ScoreViewportZoomTest.kt"
test -f "$CORE" && test -f "$TEST"
grep -Fq 'var staffZoom by remember(score.id)' "$UI"
grep -Fq 'ScoreViewportZoom.button(staffZoom' "$UI"
grep -Fq 'ScoreViewportZoom.pinch(staffZoom' "$UI"
grep -Fq 'gesture.calculateZoom()' "$UI"
grep -Fq 'gesture.calculateCentroid().x' "$UI"
grep -Fq 'gesture.changes.count { it.pressed } >= 2' "$UI"
grep -Fq 'ScoreViewportZoom.logicalCoordinate(screenPoint.x, zoom)' "$UI"
grep -Fq 'scale(scaleX = zoom, scaleY = zoom, pivot = Offset.Zero)' "$UI"
grep -Fq 'ScoreViewportZoom.anchoredScroll(' "$UI"
grep -Fq 'modifier = Modifier.width(canvasWidth * zoom)' "$UI"
grep -Fq '.height(staffViewports[index].heightDp.dp * zoom)' "$UI"
grep -Fq 'Modifier.width(width * zoom).height(verticalViewport.heightDp.dp * zoom)' "$UI"
grep -Fq 'val focusX = ScoreViewportZoom.screenCoordinate(' "$UI"
echo 'Zoom and touch-selection source contract: OK (UI runtime pending Android)'
