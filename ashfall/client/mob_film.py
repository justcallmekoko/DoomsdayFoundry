"""Combine two forest captures with server health samples."""
from pathlib import Path
import bisect, re, subprocess, sys
from validate_capture import mob_samples

front,side=[Path(s).resolve() for s in sys.argv[1:]]
frames=[]
events=[]
def time(t):
    return f'0:{t//1200:02}:{t//20%60:02}.{t%20*5:02}'

def text(a,b,x,y,content,size=25,color='FFFFFF'):
    if b<=a:return
    cmd=f'{{\\pos({x},{y})\\fs{size}\\c&H{color}&}}'
    events.append(f'Dialogue: 0,{time(a)},{time(b)},UI,,0,0,0,,{cmd}{content}')

def clip(folder,label,start,end,repeat):
    mobs=mob_samples(folder)
    log=(folder/'client.log').read_text(errors='replace')
    impact=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])-int(re.search(r'FX DISTANCE .*?tick=(\d+)',log)[1])
    files={int(p.stem[5:])-impact:p for p in (folder/'frames').glob('shot-*.png')}
    keys=sorted(files)
    assert keys[0]<=start and keys[-1]>=end-1
    a=len(frames)
    for t in range(start,end):
        text(len(frames),len(frames)+repeat,1150,30,f'T {t/20:+06.2f} s',25,'99DAFF')
        frames.extend([files[keys[bisect.bisect_right(keys,t)-1]]]*repeat)
    b=len(frames)
    text(a,b,181,30,label,28)
    text(a,b,640,30,'200 CRYSTALS    /    256 CHUNKS' if repeat==1 else 'REPLAY    /    0.2x SPEED',23,'99DAFF')
    for j,i in enumerate([2,4,1,3,0]):
        data=mobs[i]
        initial=data[192][0]
        hit=next(t for t in sorted(data) if data[t][0]<initial)
        h=a+(hit-start)*repeat
        x=128+j*256
        text(a,b,x,806,['COW','SHEEP','PIG','BEE 2','BEE 1'][i],21,'CBC6BB')
        text(a,h,x,837,f'{initial:.2f} HP',27,'BCED94')
        text(h,b,x,837,f'{data[hit][0]:.2f} HP',27,'84A0FF')

clip(front,'01     Forest floor',-85,314,1)
clip(front,'01     Forest floor',178,229,5)
clip(side,'02     Side view',112,315,1)
clip(side,'02     Side view',178,240,5)
header="""[Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 860
[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: UI,Segoe UI Semibold,26,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,0,0,5,0,0,0,1
[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
"""
(front/'mobs.ass').write_text(header+'\n'.join(events),encoding='utf8')
graph=f'pad=1280:860:0:60:color=0x101820,ass=mobs.ass,fade=t=out:st={len(frames)/20-.5}:d=.5'
graph=graph.replace('d=.5','d=0.5')
with subprocess.Popen(['ffmpeg','-v','error','-xerror','-y','-f','image2pipe','-framerate','20','-c:v','png','-i','pipe:0','-vf',graph,'-an','-c:v','libx264','-preset','veryfast','-pix_fmt','yuv420p','-crf','14','-movflags','+faststart',front.parent/'Forest-Mobs-0.4.4.mp4'],stdin=subprocess.PIPE,cwd=front) as proc:
    for path in frames:proc.stdin.write(path.read_bytes())
    proc.stdin.close()
    if proc.wait():raise RuntimeError('Encoding failed')
