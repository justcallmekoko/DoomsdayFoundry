"""Validate ash exposure and render the Survival capture with the game's own audio."""
import bisect
from pathlib import Path
import re
import subprocess
import sys
import numpy as np
from scipy.signal import correlate

d=Path(sys.argv[1]).resolve()
client=(d/'client.log').read_text(errors='replace')
server=(d/'server.log').read_text(errors='replace')
duration=45
assert 'DUST distance=400 radius=96' in server and 'CLINIC end meter' in server
samples={int(t):tuple(map(float,v)) for t,*v in re.findall(
    r'DUST (\d+) field=(\S+) air=(\S+) ground=(\S+) dose=(\S+)',server)}
assert len(samples)>=45 and all(row[0]==0 for row in samples.values())
assert samples[60][1:3]==(0,0)
assert any(air>0 and ground==0 for t,(_,air,ground,_) in samples.items() if t<=220)
assert samples[200][3]>samples[60][3]
assert all(samples[t][1]==0 and samples[t][2]>0 for t in range(500,620,20))
assert samples[600][3]>samples[500][3]
assert samples[800][1:3]==(0,0)
assert 'Unknown sound event: ashfall' not in client
frames={int(p.stem.split('-')[1]):p for p in (d/'frames').glob('take-*.png')}
keys=sorted(frames)
assert keys[0]==0 and keys[-1]>=duration*20-1 and max(b-a for a,b in zip(keys,keys[1:]))<=10
def audio(path):
    raw=subprocess.check_output(['ffmpeg','-v','error','-i',path,'-ac','1','-ar','12000','-f','f32le','-'])
    return np.frombuffer(raw,dtype='<f4')

recording=audio(d/'game.wav')
offset=int((d/'audio-start.txt').read_text())/(48000*8)
sound=audio(Path(__file__).resolve().parents[1]/'sounds'/'geiger_0.ogg')
for a,b in [(7,11),(25,31)]:
    part=recording[int((offset+a)*12000):int((offset+b)*12000)]
    peak=correlate(part,sound,'valid').max()/np.dot(sound,sound)
    print('Click match',a,peak)
    assert peak>.045
def stamp(t):
    return f'0:00:{t:05.2f}'
notes=[
    (0,5,'Before ashfall','Survival test   /   Geiger counter in the offhand'),
    (5,11.5,'Falling ash','The local rate rises before ash settles nearby.'),
    (11.5,20,'Ash builds up','Falling and settled ash both contribute. Deposition accelerated.'),
    (20,25,'The wind clears','Storm and deposits advanced by 14 min 41.5 s.'),
    (25,31,'Settled ash only','Watch the dose climb even after the air clears.'),
    (31,38,'Clearing the deck','The test removes ash in rows around the player.'),
    (38,45,'After cleanup','The local rate returns to zero.')]
ass="""[Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 820
[V4+ Styles]
Format: Name,Fontname,Fontsize,PrimaryColour,SecondaryColour,OutlineColour,BackColour,Bold,Italic,Underline,StrikeOut,ScaleX,ScaleY,Spacing,Angle,BorderStyle,Outline,Shadow,Alignment,MarginL,MarginR,MarginV,Encoding
Style: Head,Segoe UI,29,&H0086E5FF,&H0,&H0013171D,&H0,-1,0,0,0,100,100,0,0,1,1,0,7,0,0,0,1
Style: Body,Segoe UI,21,&H00FFFFFF,&H0,&H0013171D,&H0,0,0,0,0,100,100,0,0,1,1,0,7,0,0,0,1
[Events]
Format: Layer,Start,End,Style,Name,MarginL,MarginR,MarginV,Effect,Text
"""
for a,b,title,body in notes:
    for style,y,text in [('Head',16,title),('Body',53,body),('Head',16,'400 blocks downwind'),('Body',53,'Original radius   /   96 blocks')]:
        ass+=f'Dialogue: 1,{stamp(a)},{stamp(b)},{style},,0,0,0,,{{\\pos({30 if text in (title,body) else 960},{y})\\fad(130,160)}}{text}\n'
(d/'clinic.ass').write_text(ass)
output=d.parent/'DoomsdayFoundry-0.4.37-Ash-Geiger.mp4'
proc=subprocess.Popen(['ffmpeg','-v','error','-y','-f','image2pipe','-framerate','20','-vcodec','png','-i','-',
    '-ss',str(offset),'-i','game.wav','-t',str(duration),'-vf','pad=1280:820:0:100:color=0x0c1824,ass=clinic.ass','-threads','5','-af','alimiter=limit=0.75:level=false','-c:v','libx264','-preset','veryfast',
    '-crf','17','-pix_fmt','yuv420p','-c:a','aac','-b:a','192k','-movflags','+faststart',output],stdin=subprocess.PIPE,cwd=d)
for i in range(duration*20):
    proc.stdin.write(frames[keys[bisect.bisect_right(keys,i)-1]].read_bytes())
proc.stdin.close()
assert proc.wait()==0
print(output)
