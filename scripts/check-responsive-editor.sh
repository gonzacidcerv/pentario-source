#!/bin/sh
# Static contract complements JVM-only geometry tests; real Compose UI still needs Android build.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
EDITOR="$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
LIBRARY="$ROOT/app/src/main/java/org/partituras/app/ui/PartiturasApp.kt"
GRADLE="$ROOT/app/build.gradle.kts"
grep -Fq 'EditorViewport.forWindow' "$EDITOR"
grep -Fq 'val isSplit = viewport.splitWorkspace' "$EDITOR"
grep -Fq 'scorePanel(Modifier.fillMaxWidth().weight(1f))' "$EDITOR"
grep -Fq 'Surface(Modifier.width(viewport.sidebarWidthDp.dp).fillMaxHeight()' "$EDITOR"
grep -Fq 'ModalBottomSheet(onDismissRequest = { toolsVisible = false })' "$EDITOR"
grep -Fq 'val pianoScroll = rememberScrollState()' "$EDITOR"
grep -Fq 'val staffViewports = rows.mapIndexed' "$EDITOR"
grep -Fq 'val verticalViewport = staffCanvasViewport(visible, clef)' "$EDITOR"
grep -Fq 'verticalViewport.staffTopDp.dp.toPx()' "$EDITOR"
grep -Fq 'staffViewports[index].heightDp.dp * zoom' "$EDITOR"
grep -Fq 'StaffCanvasViewport.includesTouchY' "$EDITOR"
grep -Fq 'PianoViewport.OCTAVES' "$EDITOR"
grep -Fq '@OptIn(ExperimentalMaterial3Api::class)' "$EDITOR"
grep -Fq 'PianoWhiteKey(NoteStep.A, 0, whiteWidthDp, onKey)' "$EDITOR"
grep -Fq 'PianoWhiteKey(NoteStep.B, 0, whiteWidthDp, onKey)' "$EDITOR"
grep -Fq 'PianoBlackKey(NoteStep.A, 0,' "$EDITOR"
grep -Fq 'PianoWhiteKey(NoteStep.C, 8, whiteWidthDp, onKey)' "$EDITOR"
grep -Fq 'PianoViewport.targetPx(4, availablePx, whitePx)' "$EDITOR"
grep -Fq 'horizontalScroll(scroll)' "$EDITOR"
grep -Fq 'key = "score-editor-instructions"' "$EDITOR" || grep -Fq 'item(key = "score-editor-instructions")' "$EDITOR"
grep -Fq 'val splitLibrary = EditorViewport.forWindow' "$LIBRARY"
grep -Fq 'documentsList(Modifier.fillMaxHeight().weight(1f))' "$LIBRARY"
grep -Fq 'applicationIdSuffix = ".redesign"' "$GRADLE"
# Original note edits remain wired; no new keyboard instrument simulation.
for pattern in 'viewModel.addNote(written' 'viewModel.preview(written' 'viewModel.changeSinglePitch' 'viewModel.fillRest' 'viewModel.insertAt(activeGap.measure'; do
    grep -Fq "$pattern" "$EDITOR"
done
"$ROOT/scripts/check-editor-layout-local.sh"
echo 'Responsive panes / 88-key piano / editing callbacks / isolated debug build: PASS (static + JVM)'
