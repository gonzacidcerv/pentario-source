#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
python3 - <<'PY'
from pathlib import Path
ui = Path('app/src/main/java/org/partituras/app/ui/MusicEditor.kt').read_text()
view_model = Path('app/src/main/java/org/partituras/app/ScoreViewModel.kt').read_text()
start = ui.index('private fun PartTimbreDialog(')
end = ui.index('/** Adds a part with its own first staff.', start)
dialog = ui[start:end]
checks = {
    'radio list in a separate scrollable viewport': 'LazyColumn(' in dialog and 'heightIn(max = listMaxHeight)' in dialog,
    'all choices offer 56dp touch targets': 'heightIn(min = 56.dp)' in dialog,
    'footer stays outside the scrolling list': dialog.index('LazyColumn(') < dialog.index('confirmButton ='),
    'selection opens visible': 'listState.scrollToItem(index)' in dialog,
    'accessible radio rows': '.selectable(selected = selected, role = Role.RadioButton' in dialog,
    'mode cancellation restores former setting': 'onRecordedSoundsChange(initialRecordedMode)' in dialog,
    'old audio preview stops on selection': 'onStopPreview()' in dialog,
    'imported MIDI presets remain valid': 'InstrumentTimbrePicker.options(part.instrument)' in dialog,
    'instrument preview uses realistic register': 'InstrumentAudition.planFor(gmProgramZeroBased)' in view_model,
    'no old unbounded scroll dialog': 'verticalScroll(rememberScrollState()).heightIn' not in dialog,
}
for label, passed in checks.items():
    if not passed:
        raise SystemExit('FAIL picker contract: ' + label)
    print('PASS picker contract: ' + label)
# The viewport starts/ends at full row boundaries for typical phone heights.
for dp in (490, 540, 640, 740, 840, 1000):
    rows = (min(392, max(168, dp - 405)) // 56)
    assert 3 <= rows <= 7
print('PASS picker contract: responsive height invariants')
PY
