#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
python3 - <<'PYI'
from pathlib import Path
s=Path('app/src/main/java/org/partituras/app/ui/LocalizedText.kt').read_text()
needle='androidx.compose.material3.Text('
assert s.count(needle) == 1, 'Expected precisely one Compose Text forwarding call'
body=s.split(needle,1)[1].split('\n    )',1)[0]
args=('text','modifier','color','fontSize','fontStyle','fontWeight','fontFamily',
      'letterSpacing','textDecoration','textAlign','lineHeight','overflow',
      'softWrap','maxLines','minLines','onTextLayout','style')
for arg in args:
    assert f'{arg} = {"localized" if arg == "text" else arg}' in body, f'Missing named argument: {arg}'
assert body.count('=') == len(args), 'Found unexpected or positional argument in Compose Text call'
print('Compose Text named-argument forwarding: PASS (static regression guard)')
PYI
