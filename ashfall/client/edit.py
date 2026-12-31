"""Assemble matched in-game takes at 20 game ticks per second. Usage: python edit.py WIDE_DIR [CLOSE_DIR | --wind | --forest]."""
import bisect,json,re,subprocess,sys
from pathlib import Path
wide=Path(sys.argv[1]).resolve()
wind='--wind' in sys.argv
canopy='--forest' in sys.argv
close=Path(sys.argv[2]).resolve() if len(sys.argv)>2 and not (wind or canopy) else wide
def index(d):
    return {int(p.stem.split('-')[1]):p for p in sorted((d/'frames').glob('*.png'))}
def tick(d):
    log=(d/'client.log').read_text(errors='replace')
    return int(re.search('FX SCALE .*?tick=(\\d+)',log)[1])-int(re.search('FX DISTANCE .*?tick=(\\d+)',log)[1])
w,c=index(wide),index(close)

impact=tick(wide)
def clip(frames,a,b):
    keys=sorted(frames)
    assert keys and keys[0]<=a and keys[-1]>=b-1
    return [frames[keys[bisect.bisect_right(keys,i)-1]] for i in range(a,b)]
def take(name):
    a,b=takes[name]
    return [k for k in w if a<=k<=b]
def sequence(name):
    keys=take(name)
    return clip(w,keys[0],keys[-1]+1)
seq=[]
title="""[Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 720
ScaledBorderAndShadow: yes
[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Tag,Segoe UI Semibold,19,&H009CD8FF,&H000000FF,&H90000000,&H90000000,0,0,0,0,100,100,2,0,1,1,1,1,48,38,81,1
Style: Main,Segoe UI Semibold,32,&H00FFFFFF,&H000000FF,&HB0000000,&H90000000,0,0,0,0,100,100,0,0,1,1,1,1,48,38,42,1
[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
"""
def tm(n):
    return f'0:{n//1200:02d}:{(n//20)%60:02d}.{n%20*5:02d}'
def card(tag,label,duration=4,offset=0):
    global title
    a=len(seq)+round(offset*20)
    for style,text in [('Tag',tag),('Main',label)]:
        title+=f'Dialogue: 0,{tm(a)},{tm(a+round(20*duration))},{style},,0,0,0,,{{\\fad(220,320)}}{text}\n'
if canopy:
    card('DOOMSDAYFOUNDRY     /     200 kg U-235','Forest floor     /     402 blocks from impact',2.5)
    seq+=clip(w,impact-55,impact+330)
    card('REPLAY     /     QUARTER SPEED','Shockwave through the trees',2)
    for frame in clip(w,impact+169,impact+224):
        seq.extend([frame]*4)
    card('REAL TIME     /     +24 S','Ash moving in',3)
    seq+=clip(w,impact+480,impact+951)
    card('FOREST FLOOR     /     +65 S','Under the ash cloud',3)
    seq+=clip(w,impact+1300,impact+1510)
elif wind:
    card('DOOMSDAYFOUNDRY     /     200 kg U-235','775 blocks from impact',2.5)
    seq+=clip(w,impact-54,impact+464)
    card('200 CHUNKS EAST     /     3,200 BLOCKS','90 seconds after impact')
    seq+=clip(w,impact+1800,impact+2090)
    card('OUTER DAMAGE     /     NORTH OF IMPACT','Beyond the scorched ground')
    seq+=clip(w,2760,2990)
else:
    second=tick(close)
    takes=json.loads((wide/'takes.json').read_text())
    survey=json.loads((wide/'measurement.json').read_text())
    forest=next(p for p in survey['patches'] if p['biome']=='forest')
    assert survey['total']['columns']==481**2 and forest['matched']==forest['dry']
    # The forest contains a deep ravine. Check both sides of its rim instead
    # of assuming every dry column has a clear path to the burst.
    assert forest['changed']>=.98*forest['dry'], 'Unexpected loss of forest damage'
    if 'sheltered' in survey:
        exposed,sheltered=survey['exposed'],survey['sheltered']
        assert exposed['matched']==sheltered['matched']==25
        assert exposed['changed']==25 and sheltered['changed']==0, 'Ravine cover regression'
    else:
        assert forest['changed']==forest['dry'], 'Re-run measure.py to check terrain cover'
    card('DOOMSDAYFOUNDRY     /     200 kg U-235','Forest before impact',4.5)
    seq+=sequence('before')
    card('DISTANT HORIZONS     /     256 CHUNKS','775 blocks from the blast',4)
    if close==wide:
        keys=take('blast')
        life=int(re.search(r'FX SCALE .*?life=(\d+)',(wide/'client.log').read_text(errors='replace'))[1])
        assert keys[0]<=impact-100 and keys[-1]>=impact+life-1
        seq+=clip(w,impact-100,impact+life)
    else:
        seq+=clip(w,impact-104,impact+170)
        card('CLOSER VIEW     /     SECOND RUN','360 blocks from the blast',4)
        seq+=clip(c,second+170,second+330)
        seq+=clip(w,impact+330,impact+510)
        seq+=clip(c,second+510,second+560)
        card('CLOSER VIEW     /     +28 S','Ash begins to fall',4)
        seq+=clip(c,second+560,second+840)
        seq+=clip(w,impact+840,min(impact+1450,take('blast')[-1]+1))
    card('SAME OVERHEAD VIEW','Before impact',2.8)
    seq+=sequence('before')[:60]
    card('AFTER THE SURFACE SWEEP',f"{forest['changed']:,} of {forest['dry']:,} dry forest columns changed",5)
    seq+=sequence('after')
    card('AFTERMATH','Descending toward the crater',3.8)
    seq+=sequence('flight')
    seq+=sequence('ground')
(wide/'film.ass').write_text(title,encoding='utf8')
print(len(seq)/20,'seconds',flush=True)
with subprocess.Popen(['ffmpeg','-loglevel','error','-y','-f','image2pipe','-framerate','20','-c:v','png','-i','pipe:0','-vf',f"ass=film.ass,fade=t=out:st={len(seq)/20-1}:d=1",'-c:v','libx264','-pix_fmt','yuv420p','-preset','veryfast','-crf','15','-movflags','+faststart',wide.parent/('Forest.mp4' if canopy else 'Wind.mp4' if wind else 'DoomsdayFoundry.mp4')],cwd=wide,stdin=subprocess.PIPE) as process:
    for p in seq:process.stdin.write(p.read_bytes())
    process.stdin.close()
    if process.wait():raise RuntimeError('encode failed')
