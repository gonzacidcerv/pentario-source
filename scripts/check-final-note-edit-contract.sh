#!/bin/sh
# Validate interaction wiring and language help without Android SDK.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
ROOT="$ROOT" python3 - <<'PY'
import os,re,xml.etree.ElementTree as ET
from pathlib import Path
r=Path(os.environ['ROOT'])
s=(r/'app/src/main/java/org/partituras/app/ui/MusicEditor.kt').read_text()
assert 'val selectedNote = selectedEvent as? ScoreEvent.Note' in s
p=s.split('val pianoPanel: @Composable () -> Unit = {',1)[1].split('Column(Modifier.fillMaxSize())',1)[0]
assert p.index('if (selectedNote != null) {') < p.index('else if (replaceMode && selectedEvent is ScoreEvent.Rest)')
assert p.index('if (selectedNote != null) {') < p.index('else if (chordMode)')
assert 'viewModel.changeSinglePitch(selectedNote.id, activePitchIndex, written)' in p
assert 'viewModel.preview(written, activeStaff.id)' in p
assert 'selectedId = null' not in p.split('if (selectedNote != null) {',1)[1].split('else if (replaceMode',1)[0]
assert 'fun auditionPitchDrag(staffId: String, written: WrittenPitch)' in s
assert 'viewModel.preview(written, staffId)' in s
assert 'val currentOnPitchPreview by rememberUpdatedState(onPitchPreview)' in s
assert 'var lastAuditionMidi = original.chromaticMidi' in s
assert 'if (next.chromaticMidi != lastAuditionMidi)' in s
assert 'currentOnPitchPreview(next)' in s
assert s.count('onPitchPreview = {') == 3
assert s.count('onPitchDrag = {') == 3
assert 'ScorePitchDrag.preview(original, distance, perSemitone, key)' in s
assert 'onLongPress = { screenPoint ->' in s
assert 'fun resumeWritingAtEnd()' in s
assert 'fun finishPitchDrag' in s
help=(r/'app/src/main/java/org/partituras/app/ui/AppInformationContent.kt').read_text()
assert 'Con una nota seleccionada, toca una tecla del piano' in help
assert 'cada semitono suena con el instrumento de su parte' in help
for lang in ('es','en','fr','de','it','pt'):
    directory='values' if lang=='es' else f'values-{lang}'
    p=r/'app/src/main/res'/directory/'strings.xml'
    values={e.attrib['name']: e.text or '' for e in ET.parse(p).getroot()}
    assert 'info_instructions_body_2' in values
    assert len(values['info_instructions_body_2']) > 250,(lang,values['info_instructions_body_2'])
    assert 'ui_271' in values
print('Selected piano pitch replacement, semitone audition, six-language help: PASS (static wiring)')
PY
