#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
ROOT="$ROOT" python3 - <<'PY'
import os,re,xml.etree.ElementTree as ET
from pathlib import Path
r=Path(os.environ['ROOT'])
languages=('es','en','fr','de','it','pt')
all_keys={}
for lang in languages:
    directory='values' if lang=='es' else f'values-{lang}'
    p=r/'app/src/main/res'/directory/'strings.xml'
    data=ET.parse(p).getroot()
    keys={tag.attrib['name']:tag.text for tag in data}
    assert len(keys)==len(data)
    all_keys[lang]=keys
    assert len(keys)>=260,(lang,len(keys))
    for i in range(6):
        assert keys.get(f'info_about_heading_{i}')
        assert len(keys.get(f'info_about_body_{i}',''))>=100
    for i in range(10):
        assert keys.get(f'info_instructions_heading_{i}')
        assert len(keys.get(f'info_instructions_body_{i}',''))>=70
base=set(all_keys['es'])-{'app_name','app_credits'}
for lang in languages[1:]:
    assert set(all_keys[lang])==base,lang
assert all_keys['es']['app_credits']=='Otra idea de Gonza para un mundo libre y sin anuncios'
assert 'Gonzalo Cid Cervigón' in all_keys['es']['info_about_body_0']
assert 'Cloudflare' in all_keys['es']['info_about_body_1']
assert 'IP' in all_keys['en']['info_about_body_1']
manifest=(r/'app/src/main/AndroidManifest.xml').read_text()
assert 'android:localeConfig="@xml/locales_config"' in manifest
assert 'android.permission.INTERNET' in manifest
loc=ET.parse(r/'app/src/main/res/xml/locales_config.xml').getroot()
assert set(element.attrib['{http://schemas.android.com/apk/res/android}name'] for element in loc)==set(languages)
wf=(r/'.github/workflows/android.yml').read_text()
assert 'android-actions/setup-android@v4' in wf and 'workflow_dispatch:' in wf
assert 'actions/cache@v4' in wf
code=(r/'app/src/main/java/org/partituras/app/updates/CloudflareUpdates.kt').read_text()
for term in ['MAX_BYTES = 16 * 1024','connectTimeout = 4000','readTimeout = 4000','instanceFollowRedirects = false','last_checked','PENTARIO_DISTRIBUTION']:
    assert term in code,term
assert 'no recopila partituras' in (r/'app/src/main/java/org/partituras/app/ui/AppInformationContent.kt').read_text()
print(f'Internationalization: {len(languages)} locales, {len(base)} translated keys, 16 help sections each; update permission & privacy checked')
PY
bash "$ROOT/scripts/check-updates-offline.sh"
