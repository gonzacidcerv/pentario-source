#!/usr/bin/env python3
"""Build Android resources and the exact-match UI translation adapter.
The TSV source is intentionally versioned for human review and F-Droid releases.
"""
from pathlib import Path
from xml.sax.saxutils import escape
import re
ROOT=Path(__file__).resolve().parents[1]
LOCALES=['es','en','fr','de','it','pt']
rows=[];seen=set()
for line in (ROOT/'scripts/i18n-ui.tsv').read_text(encoding='utf-8').splitlines():
    if not line.strip():continue
    fields=line.split('\t')
    assert len(fields)==6,(len(fields),line)
    if fields[0] in seen:continue
    seen.add(fields[0]);rows.append(fields)
source=(ROOT/'app/src/main/java/org/partituras/app/ui/AppInformationContent.kt').read_text()
# Keep tests' source of truth by parsing InformationSection in each list.
sections={}
for section_name in ('about','instructions'):
    block=source.split('val '+section_name+': List<InformationSection> = listOf(',1)[1]
    block=block.split('\n    )',1)[0]
    pairs=re.findall(r'InformationSection\(\s*"((?:\\.|[^"\\])*)",\s*"((?:\\.|[^"\\])*)"\s*\)',block)
    assert len(pairs)==(6 if section_name=='about' else 10),(section_name,len(pairs))
    sections[section_name]=[(bytes(p[0],'utf-8').decode('unicode_escape') if '\\' in p[0] and '\\u' in p[0] else p[0],
                            bytes(p[1],'utf-8').decode('unicode_escape') if '\\u' in p[1] else p[1]) for p in pairs]
# Carefully override obsolete privacy wording and explain that HTTPS leaks connection metadata to host.
sections['about'][1]=('Privacidad y actualizaciones',
    'PENTARIO no recopila datos de tus partituras, no incluye anuncios ni analítica. Si activas la comprobación de actualizaciones, consulta por HTTPS un archivo público de Cloudflare; el alojamiento puede ver tu dirección IP y datos técnicos de la conexión. No se envían partituras, nombres ni contenido musical.')
sections['about'][2]=('Datos guardados en el dispositivo',
    'Las partituras, copias locales de recuperación, preferencias de sonido e idioma se guardan en este dispositivo. Sin cuentas ni sincronización automática. Las copias automáticas en la nube de Android están desactivadas.')
translations={}
for line in (ROOT/'scripts/i18n-information.tsv').read_text(encoding='utf-8').splitlines():
    lang,section,title,body=line.split('|',3)
    assert lang in LOCALES and lang!='es'
    translations[(lang,section)]=(title,body)
assert len(translations)==5*16

def xmltext(s):
    # Android aapt resource string apostrophes need escaped even if XML valid.
    return escape(s).replace("'", "\\'").replace('@','\\@').replace('?','\\?')
for j,lang in enumerate(LOCALES):
    directory=ROOT/'app/src/main/res'/('values' if lang=='es' else f'values-{lang}')
    directory.mkdir(exist_ok=True,parents=True)
    strings={}
    if lang=='es':
        strings['app_name']='PENTARIO'
        strings['app_credits']='Otra idea de Gonza para un mundo libre y sin anuncios'
    for i,rec in enumerate(rows):
        if '${' in rec[0]:continue
        strings[f'ui_{i:03d}'] = rec[j]
    for sec,records in sections.items():
        for i,(title,body) in enumerate(records):
            if lang!='es': title,body=translations[(lang, ('a' if sec=='about' else 'i')+str(i))]
            strings[f'info_{sec}_heading_{i}']=title
            strings[f'info_{sec}_body_{i}']=body
    content='<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
    content+=''.join(f'    <string name="{k}">{xmltext(v)}</string>\n' for k,v in strings.items())
    content+='</resources>\n'
    (directory/'strings.xml').write_text(content,encoding='utf-8')

# Create a type-safe lookup; only exact Spanish UI labels are translated.
ktlines=['package org.partituras.app.ui','', 'import org.partituras.app.R','',
    'internal object UiTranslations {','    val ids: Map<String, Int> = mapOf(']
for i,r in enumerate(rows):
    if '${' in r[0]:continue
    source_text=r[0].replace('\\','\\\\').replace('"','\\"').replace('$','\\$')
    ktlines.append('        "'+source_text+'" to R.string.ui_%03d,'%i)
ktlines+=['    )','}']
(ROOT/'app/src/main/java/org/partituras/app/ui/UiTranslations.kt').write_text('\n'.join(ktlines)+'\n')
# Compose translations of extended help keep ordinal positions in Spanish source.
refs=['package org.partituras.app.ui','', 'import org.partituras.app.R','', 'internal object InformationStringIds {',
 '  val aboutHeading = listOf('+', '.join('R.string.info_about_heading_'+str(i) for i in range(6))+')',
 '  val aboutBody = listOf('+', '.join('R.string.info_about_body_'+str(i) for i in range(6))+')',
 '  val instructionHeading = listOf('+', '.join('R.string.info_instructions_heading_'+str(i) for i in range(10))+')',
 '  val instructionBody = listOf('+', '.join('R.string.info_instructions_body_'+str(i) for i in range(10))+')', '}']
(ROOT/'app/src/main/java/org/partituras/app/ui/InformationStringIds.kt').write_text('\n'.join(refs)+'\n')
print('Generated',len(rows),'UI entries,',len(translations),'help translations for six languages')
