"""Generate PHAZ6's factory table from the two dry test notes per voice."""
from collections import Counter
from pathlib import Path
import re
import zipfile

import numpy as np

root = Path(__file__).resolve().parents[1]
# name hint, drive/chorus/delay/room, compressor/phaser, amount/width/strength/mode
profiles = {
    "drums": (r"DRUM|KICK|SNARE|TOM|PERC|HAT|CYMB|CONGA|BONGO|TIMBAL|CLAP|RIMSHOT", (4,0,0,7,22,0,3,16,30,0)),
    "bass": (r"BASS(?!OON)|BAS[ .0-9]|SYNBA|SLAP|FRETLESS", (6,3,0,3,24,0,6,12,64,0)),
    "bell": (r"BELL|CHIME|GLOCK|CELEST|VIBE|VIBRA|MUSICBOX|TINK|GLASS|CRYST", (0,7,10,24,4,0,12,53,46,3)),
    "electric": (r"RHOD|E[ .-]?PI|WURL|CLAV|DX[ .]?EP|EP[ 0-9]|TINE", (2,21,5,16,10,8,15,55,65,2)),
    "organ": (r"ORGAN|HAMMOND|B-?3|DRAWBAR", (5,17,0,13,12,13,10,36,57,1)),
    "keys": (r"PIAN|KEY|HARPSI|GRAND", (0,6,0,18,9,0,8,38,52,4)),
    "pluck": (r"PLUK|PLUCK|GUIT|GTR|HARP|KOTO|BANJO|SITAR|(?<!F)LUTE$|MANDOL|PIZZ|MARIM|XYLO", (2,9,8,14,12,0,10,32,58,1)),
    "pad": (r"PAD|CHOIR|VOX|VOCAL|VOICE|ANGEL|SPACE|CLOUD|WARM|CHORAL", (0,24,11,30,4,6,16,69,53,2)),
    "strings": (r"STR|VIOL|CELLO|ORCH|ENSEM|FIDDLE", (0,19,3,23,7,0,12,61,50,4)),
    "brass": (r"BRAS|HORN|TRUMP|TROMB|TUBA|TRPT|BONE", (4,10,0,13,14,0,9,33,54,0)),
    "wind": (r"FLUT|REED|CLAR|OBOE|BASSOON|SAX|PIPE|PAN |WHIST|BREATH|BLOW", (0,5,5,19,8,0,10,47,43,4)),
    "fx": (r"FX|NOISE|WIND|RAIN|STORM|THUNDER|WAVE|BOMB|LASER|JET|SOUND|WATER", (1,12,14,18,6,12,5,59,35,3)),
    "lead": (r"LEAD|SOLO|MOOG|SAW|SYNC|SQUARE", (5,10,13,11,14,4,11,30,62,1)),
    "synth": (r"(?!)", (2,14,7,15,10,5,10,45,52,0)),
}


def signature(data):
    h = 14695981039346656037
    for b in data:
        h = ((h ^ b) * 1099511628211) & 0xffffffffffffffff
    return h


# Approximate time to reach the fundamental. Sustained instruments must be
# playable for longer than the four-second maximum, so zero is intentional.
decay_seconds = dict(drums=.18, bass=.48, bell=1.35, electric=1.02, keys=1.45,
                     pluck=.41, synth=.78, lead=1.1, brass=.92, wind=1.12,
                     strings=1.16, fx=.64)


def pluck_value(name, family, audio, attack, sustain, tail, bright):
    name = name.upper()
    short = re.search(r"CLAV|HARPSI|PIZZ|SLAP|MALLET|PLUK|PLUCK|BANJO|KOTO|MARIM|XYLO",name)
    if not short:
        if family not in decay_seconds or attack>.12 or tail>.55:
            return 0
        if family in ("lead","strings","brass","wind","fx") and sustain>.26:
            return 0
        if family in ("bass","synth") and sustain>.65:
            return 0
    base = .38 if short else decay_seconds[family]
    # Retain the longer of the low/high register decays. Ignore silent splits.
    energy = np.sum(audio.reshape(2,288,256)**2,axis=2)
    sounding = energy.sum(axis=1)>1e-10
    cumulative = np.cumsum(energy[sounding],axis=1)
    if not len(cumulative):
        return 0
    t85 = (1+np.argmax(cumulative>=.85*cumulative[:,-1:],axis=1).max())*256/48000
    seconds = base*(.72+.57*sustain+.70*tail+.25*bright+attack)
    seconds = max(seconds,t85*(1.06+.5*bright))
    # Avoid cutting ringing keyboards short, particularly bright metallic attacks.
    if family in ("keys","bell","electric") and not short:
        seconds = max(seconds,t85*1.55)
    return int(np.clip(round(100*np.log(seconds/.025)/np.log(160)),1,100))


def design(name, audio, legacy):
    # Both registers contribute to the envelope and spectrum. Note off at block 156.
    env = np.mean(audio.reshape(2,288,256)**2, axis=(0,2))**.5
    norm = env / max(env.max(), 1e-9)
    attack = np.argmax(norm > .65) / 156
    sustain = norm[120:156].mean()
    tail = norm[170:].mean()
    held = audio[:,:156*256]
    spectrum = np.abs(np.fft.rfft(held.reshape(-1,2048)*np.hanning(2048)))**2
    power = spectrum.sum(axis=0)
    power /= max(power.sum(),1e-12)
    bright = np.sqrt(power[85:].sum())  # above ~2 kHz
    body = np.sqrt(power[:9].sum())
    peak = np.max(np.abs(held))
    crest = peak / max(np.sqrt(np.mean(held**2)),1e-8)
    fallback = ("pad" if attack>.15 or tail>.52 else "pluck" if sustain<.21
                else "bass" if body>.88 else "lead" if bright>.42 else "synth")
    family = next((k for k,(pattern,_) in profiles.items() if re.search(pattern,name.upper())),fallback)
    d,c,e,r,comp,ph,a,w,s,mode = profiles[family][1]
    if family=="synth":
        mode = 4 if bright<.14 else 0
    def scale(base, delta):
        return max(0,round(base+delta)) if base else 0
    space = [scale(d,1-4*bright-5*peak),scale(c,6*sustain-3*bright),
             scale(e,3-5*sustain-9*tail),scale(r,4-15*tail-3*sustain)]
    lo = round(1-3*body) if family!="bass" else 0
    mid = round(1-2*sustain-1.5*bright)
    hi = round(1-4*bright)
    return [*(legacy or space),lo,mid,hi,scale(comp, min(9,crest-4)+20*(peak-.2)),
            scale(ph,4*sustain-4*bright),max(1,round(a*(1-.48*bright-.4*peak))),
            round(w+10*tail+6*attack-5*body),round(s+8*sustain-14*bright),mode],family,pluck_value(name,family,audio,attack,sustain,tail,bright)


# Two-register A/B renders against 0.9.13 identified >3 dB energy loss.
# Leave high-frequency textures intact and lengthen decays on pitched attacks.
pluck_overrides = {
    0xf1b2c134624d7c62: 0,   # Shaker
    0xc221cbdb667db21f: 0,   # FANTOMES
    0x9952b12608476cf5: 0,   # AlarmClock
    0x1cbb8c68a56e0976: 0,   # CRICKETS
    0x2371011d17aea091: 0,   # Sal'sBird
    0x7719266854b6f8eb: 91,  # FuzzGuit.1
    0xa3a2f9169ba8d447: 80,  # AGOGO
    0xe8f48c11966cf62d: 83,  # DINGL 19.1
    0x8d4926edfd98709b: 88,  # HARPSI I
    0x64bfa7953197cb66: 92,  # Chirprum
    0x9c60ef60ee652740: 65,  # R CYMBAL B
    0x9f856f9b2f7038c4: 77,  # Maracas 1
}


def main():
    keys = (root/"source/KeysEffects.h").read_text()
    legacy = {int(h,16):list(map(int,v.split(","))) for h,v in re.findall(r"0x(\w+)ULL, \{([\d, ]+)\}",keys)}
    assert len(legacy)==85
    dry = np.memmap(root/"build/test-library/factory-dry.f32","f","r").reshape(1056,2,-1)
    rows, families, modes = {}, Counter(), Counter()
    with zipfile.ZipFile(root/"assets/builtin_pgm.zip") as banks:
        for i,audio in enumerate(dry):
            bank,slot = divmod(i,32)
            data = banks.read(f"SynprezFM_{bank:02}.syx" if bank else "Dexed_01.syx")
            voice = data[6+128*slot:134+128*slot]
            h = signature(voice)
            name = "".join(chr(b) if 32<=b<127 and b!=92 else " " for b in voice[-10:]).strip()
            levels,family,decay = design(name,audio,legacy.get(h))
            decay = pluck_overrides.get(h,decay)
            if h in rows:
                assert rows[h][0]==voice
                levels,decay = rows[h][1:3]
            rows.setdefault(h,(voice,levels,decay,[]))[3].append(f"{bank:02}/{slot+1:02} {name} ({family})")
            families[family]+=1
            modes[levels[-1]]+=1
    assert legacy.keys()<=rows.keys()
    lines = ["// Generated by scripts/design_factory_fx.py. Identical voices share settings."]
    for h,(_,values,decay,labels) in sorted(rows.items()):
        lines.append(f"    {{0x{h:016x}ULL, {{{', '.join(map(str,values))}}}, {decay}}}, // {' + '.join(labels)}")
    (root/"source/FactoryEffects.inc").write_text("\n".join(lines)+"\n")
    print(len(rows),families,modes)
    print("Pluck",Counter("on" if d else "off" for _,_,d,labels in rows.values() for _ in labels))


if __name__=="__main__":
    main()
