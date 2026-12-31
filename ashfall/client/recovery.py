"""Validate progression and render the Survival capture with the game's own audio."""
import bisect
from pathlib import Path
import re
import subprocess
import sys
import numpy as np
from PIL import Image
from scipy.signal import correlate

d=Path(sys.argv[1]).resolve()
client=(d/'client.log').read_text(errors='replace')
server=(d/'server.log').read_text(errors='replace')
timeline=[(int(t),int(s),float(h)) for t,s,h in re.findall(r'SYMPTOM (\d+) stage=(\d+) max=([\d.]+)',client)]
stages=[]
for t,s,h in timeline:
    assert h==(12 if s==5 else 16 if s==4 else 20),(t,s,h)
    if not stages or stages[-1]!=s:stages.append(s)
meter="CLINIC end meter" in server
duration=56 if meter else 103
if not meter:
    assert stages==[0,1,2,3,4,5,4,1,0],stages
    samples={int(t):(float(dose),float(hp)) for t,dose,hp in re.findall(
        r'CLINIC (\d+) dose=([\d.]+) max=[\d.]+ health=([\d.]+)',server)}
    # The field is removed at tick 1520. Only the second drink permits healing.
    assert samples[1520][0]==samples[1560][0]>65
    assert 35<=samples[1580][0]==samples[1700][0]<65
    assert all(0<samples[t+20][1]<=samples[t][1] for t in range(1520,1700,20))
    assert samples[1740][0]<16 and samples[1880][1]>samples[1700][1]
    assert 'CLINIC end dose=0.0 max=20.0 bottles=3' in server
assert 'Unknown sound event: ashfall' not in client
frames={int(p.stem.split('-')[1]):p for p in (d/'frames').glob('take-*.png')}
keys=sorted(frames)
assert keys[0]==0 and keys[-1]>=duration*20-1 and max(b-a for a,b in zip(keys,keys[1:]))<=10
# Check the visible icon independently of the synchronized health attribute.

icons=[] if meter else [(1,[255,219,64]),(4,[255,146,42]),(5,[255,83,66])]
for stage,rgb in icons:
    sample=next(t for t,s,h in timeline if s==stage)+10
    with Image.open(frames[keys[bisect.bisect_left(keys,sample)]]) as im:
        row=np.asarray(im.convert('RGB'))[81:153,940:].astype(int)
        assert (np.abs(row-rgb).max(axis=2)<5).sum()>100, ('Missing sickness icon',stage)

def audio(path):
    raw=subprocess.check_output(['ffmpeg','-v','error','-i',path,'-ac','1','-ar','12000','-f','f32le','-'])
    return np.frombuffer(raw,dtype='<f4')

recording=audio(d/'game.wav')
clicks=['geiger_'+str(i) for i in range(6)]
cues=clicks if meter else ['pulse','pulse_fast',*clicks]
for cue in cues:
    sound=audio(Path(__file__).resolve().parents[1]/'sounds'/(cue+'.ogg'))
    peak=correlate(recording,sound,'valid').max()/np.dot(sound,sound)
    assert peak>.045, ('Missing sound',cue,peak)

def stamp(t):
    return f'0:{t//60:02d}:{t%60:02d}.00'
notes=[
    (0,4,'Survival   /   Peaceful','One counter tracks local radiation and dose.'),
    (5,11,'Exposure begins','The field is active. Watch the yellow reading rise.'),
    (14,20,'Radiation sickness','The yellow icon appears beside Hunger.'),
    (22,27,'Weakness','Weakness now appears beside Hunger.'),
    (30,36,'Nausea','The view starts to twist.'),
    (37,41,'Test setup','Temporary absorption hearts allow prolonged exposure.'),
    (42,49,'Severe exposure','Maximum health falls to eight hearts.'),
    (72,76,'Critical exposure','Six hearts remain. The heartbeat is faster.'),
    (76,81,'Treatment   /   1 of 3','The test field is off. Local radiation drops to zero.'),
    (81,84,'Eight hearts','Healing stays blocked until the dose falls below 3.5 Sv.'),
    (84,91,'Treatment   /   2 of 3','Healing resumes. Mild exposure clears naturally.'),
    (92,97,'Treatment   /   3 of 3','The last drink clears the remaining dose.'),
    (98,103,'Recovery','Ten hearts available. Three empty bottles.')]
if meter:
    from scipy.signal import butter, sosfilt, find_peaks
    rates=[0,.1,1,10,50,150,300,0]
    assert [float(v) for v in re.findall(r'METER [0-9]+ target=([0-9.]+)',server)][:8]==rates
    offset=int((d/'audio-start.txt').read_text())//32
    band=sosfilt(butter(3,1900,btype='highpass',fs=12000,output='sos'),recording[offset:])
    counts=[]
    notes=[]
    for i,(r,avg) in enumerate(zip(rates,[.2,1.8,5.3,16,36,62,86,.2])):
        a=i*7
        part=band[(a+1)*12000:(a+6)*12000]
        peaks=find_peaks(abs(part),height=.035,distance=50)[0]
        counts.append(len(peaks)/5)
        label='Background' if not r else '100 mSv/h' if r<1 else f'{r} Sv/h'
        notes.append((a,a+7,label,f'Geiger counter   /   {avg:g} clicks per second on average'))
    print('Detected transients per second',counts)
    assert counts[6]>4*counts[2] and counts[6]>45 and counts[7]<3
ass="""[Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 720
[V4+ Styles]
Format: Name,Fontname,Fontsize,PrimaryColour,SecondaryColour,OutlineColour,BackColour,Bold,Italic,Underline,StrikeOut,ScaleX,ScaleY,Spacing,Angle,BorderStyle,Outline,Shadow,Alignment,MarginL,MarginR,MarginV,Encoding
Style: Head,Segoe UI,29,&H0086E5FF,&H0,&H0013171D,&H0,-1,0,0,0,100,100,0,0,1,1,0,7,0,0,0,1
Style: Body,Segoe UI,21,&H00FFFFFF,&H0,&H0013171D,&H0,0,0,0,0,100,100,0,0,1,1,0,7,0,0,0,1
[Events]
Format: Layer,Start,End,Style,Name,MarginL,MarginR,MarginV,Effect,Text
"""
for a,b,title,body in notes:
    for style,y,text in [('Head',26,title),('Body',60,body)]:
        ass+=f'Dialogue: 1,{stamp(a)},{stamp(b)},{style},,0,0,0,,{{\\pos(30,{y})\\fad(130,160)}}{text}\n'
(d/'clinic.ass').write_text(ass)
# The wave writer stores two 32-bit floats per sample at 48 kHz.
offset=int((d/'audio-start.txt').read_text())/(48000*8)
output=d.parent/('DoomsdayFoundry-0.4.23-Geiger.mp4' if meter else 'DoomsdayFoundry-0.4.23-Recovery.mp4')
proc=subprocess.Popen(['ffmpeg','-v','error','-y','-f','image2pipe','-framerate','20','-vcodec','png','-i','-',
    '-ss',str(offset),'-i','game.wav','-t',str(duration),'-vf','ass=clinic.ass','-c:v','libx264','-preset','fast',
    '-crf','17','-pix_fmt','yuv420p','-c:a','aac','-b:a','192k','-movflags','+faststart',output],stdin=subprocess.PIPE,cwd=d)
for i in range(duration*20):
    proc.stdin.write(frames[keys[bisect.bisect_right(keys,i)-1]].read_bytes())
proc.stdin.close()
assert proc.wait()==0
print(output,stages)
