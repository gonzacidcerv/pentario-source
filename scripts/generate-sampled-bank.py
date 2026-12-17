#!/usr/bin/env python3
"""Render PENTARIO 104-sample PCM bank from MIT FluidR3Mono_GM.sf3.
Requires libfluidsynth 3 and numpy only during the build (never in Android).
Source: Ubuntu fluidr3mono-gm-soundfont package (MIT), original MuseScore.
The source SoundFont is NOT added to the APK: the compact generated PCM is.
Do not use the former TimGM6mb.sf2 GPL-2-only source for releases.
"""
import argparse
import ctypes as C
import hashlib
import os
import struct
from pathlib import Path
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_FONT = Path('/usr/share/sounds/sf3/FluidR3Mono_GM.sf3')
DEFAULT_OUT = ROOT / 'app' / 'src' / 'main' / 'assets' / 'soundbank' / 'pentario-samples-v1.psb' 
RATE = 22050
DURATION = 1.75
# Ordinals must match InstrumentTimbres.kt, except non-GM synthetic percussion.
PROGRAMS = [0, 9, 19, 24, 33, 40, 42, 56, 57, 65, 71, 73, 80]
SUSTAINED = {2, 5, 6, 7, 8, 9, 10, 11, 12}

lib = C.CDLL('libfluidsynth.so.3')
def bind(name, result, *args):
    f = getattr(lib, name)
    f.restype = result
    f.argtypes = args
    return f
ptr=C.c_void_p
new_settings=bind('new_fluid_settings',ptr)
setnum=bind('fluid_settings_setnum',C.c_int,ptr,C.c_char_p,C.c_double)
setint=bind('fluid_settings_setint',C.c_int,ptr,C.c_char_p,C.c_int)
new_synth=bind('new_fluid_synth',ptr,ptr)
sfload=bind('fluid_synth_sfload',C.c_int,ptr,C.c_char_p,C.c_int)
program=bind('fluid_synth_program_change',C.c_int,ptr,C.c_int,C.c_int)
notesoff=bind('fluid_synth_all_sounds_off',C.c_int,ptr,C.c_int)
noteon=bind('fluid_synth_noteon',C.c_int,ptr,C.c_int,C.c_int,C.c_int)
render=bind('fluid_synth_write_float',C.c_int,ptr,C.c_int,ptr,C.c_int,C.c_int,ptr,C.c_int,C.c_int)
delete_synth=bind('delete_fluid_synth',None,ptr)
delete_settings=bind('delete_fluid_settings',None,ptr)

def generate(font: Path, out: Path):
    if not font.is_file():
        raise FileNotFoundError(f'MIT FluidR3Mono source not found: {font}')
    with font.open('rb') as f:
        riff = f.read(12)
    if len(riff) != 12 or riff[:4] != b'RIFF' or riff[8:12] != b'sfbk':
        raise ValueError(f'Not a SoundFont RIFF/sfbk file: {font}')
    if font.name != 'FluidR3Mono_GM.sf3':
        raise ValueError('Refusing to generate release data from a non-FluidR3Mono source')
    settings=new_settings()
    setnum(settings,b'synth.sample-rate',RATE)
    setnum(settings,b'synth.gain',0.24)
    setint(settings,b'synth.reverb.active',0)
    setint(settings,b'synth.chorus.active',0)
    setint(settings,b'synth.polyphony',256)
    synth=new_synth(settings)
    try:
        assert sfload(synth,str(font).encode(),1)>=0, 'Unable to load SoundFont'
        entries=[]
        n=int(DURATION*RATE)
        for patch, gm in enumerate(PROGRAMS):
            roots = (36,48,60,72) if patch == 4 else (44,56,68,80)
            if patch == 6: roots = (36,48,60,72)
            if patch == 11: roots = (56,68,80,92)
            for root in roots:
                for vel in (64, 106):
                    notesoff(synth,0)
                    assert program(synth,0,gm) == 0
                    assert noteon(synth,0,root,vel)==0
                    left=np.zeros(n,dtype=np.float32)
                    right=np.zeros(n,dtype=np.float32)
                    assert render(synth,n,left.ctypes.data,0,1,right.ctypes.data,0,1)==0
                    mono=(left+right)*0.5
                    # Remove DC and normalise to a moderate, consistent level.
                    mono -= np.mean(mono)
                    window=mono[:int(RATE*.60)]
                    rms=float(np.sqrt(np.mean(window**2)))
                    peak=float(np.max(np.abs(mono)))
                    if rms<.00005 or peak<.0002:
                        raise RuntimeError(f'Silent GM instrument: patch={patch} gm={gm} root={root}')
                    scale=min(.97/peak,.205/rms)
                    mono*=scale
                    # Ensure strict zero at the beginning; the voice also uses
                    # a fade of a few frames when seeking into a sample.
                    fade=min(64,len(mono))
                    mono[:fade]*=np.arange(fade,dtype=np.float32)/fade
                    # One-shots are not looped and fade the end of the asset.
                    if patch not in SUSTAINED:
                        tail=int(RATE*.10)
                        mono[-tail:]*=np.linspace(1,0,tail,dtype=np.float32)
                        loop_start=loop_end=0
                    else:
                        # Sustain: blend the last 20 ms of the loop into the
                        # recorded segment beginning at loop_start. Only one
                        # secondary read is needed around each wrap.
                        loop_start=int(RATE*.64)
                        loop_end=int(RATE*1.55)
                    pcm=np.round(np.clip(mono,-.98,.98)*32767).astype('<i2').tobytes()
                    entries.append((patch,root,vel,loop_start,loop_end,pcm))
        out.parent.mkdir(parents=True,exist_ok=True)
        with out.open('wb') as f:
            f.write(b'PENTSM01')
            f.write(struct.pack('<III',1,RATE,len(entries)))
            for patch,root,vel,start,end,pcm in entries:
                f.write(struct.pack('<IIIIII',patch,root,vel,start,end,len(pcm)//2))
                f.write(pcm)
        assert len(entries) == 104
        if out.stat().st_size >= 14 * 1024 * 1024:
            raise ValueError('Generated PCM bank exceeds runtime decoder limit')
        source_hash = hashlib.sha256(font.read_bytes()).hexdigest()
        bank_hash = hashlib.sha256(out.read_bytes()).hexdigest()
        print(f'{len(entries)} independent sampled notes; {out.stat().st_size} bytes; sha256 {bank_hash}')
        print(f'MIT FluidR3Mono source sha256 {source_hash}')
        # Save version/hash to the CI logs and inside APK for auditability.
        provenance = out.parent / 'GENERATED_FROM.txt'
        provenance.write_text('Source: FluidR3Mono_GM.sf3 (MIT) from Ubuntu 24.04 package fluidr3mono-gm-soundfont 2.315-7\n'
                              'Source package: fluidr3mono-gm-soundfont '+os.environ.get('PENTARIO_FLUID_PACKAGE_VERSION', 'locally provided')+'\n'
                              'Source sha256: '+source_hash+'\n'
                              'Derived bank sha256: '+bank_hash+'\n'
                              'Renderer: libfluidsynth (build-time only), 22050 Hz mono, 104 notes\n')
    finally:
        delete_synth(synth)
        delete_settings(settings)
if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--font',type=Path, default=DEFAULT_FONT)
    parser.add_argument('--out',type=Path, default=DEFAULT_OUT)
    args=parser.parse_args()
    generate(args.font,args.out)
