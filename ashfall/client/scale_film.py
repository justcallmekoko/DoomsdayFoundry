"""Cut real game captures at 20 fps, using the recorded game ticks."""
import ast, bisect, json, re, subprocess, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import cv2
import numpy as np

base=Path('build/ashfall')
output=base/'DoomsdayFoundry-0.4.26-Scale.mp4'
bold=ImageFont.truetype('segoeuib.ttf',27)
small=ImageFont.truetype('segoeui.ttf',21)
label=ImageFont.truetype('segoeuib.ttf',20)
ink='#edf2f6'
amber='#ffbe64'
steel='#adc2d1'
def source(path):
    d=Path(path)
    log=(d/'client.log').read_text(errors='replace')
    server=(d/'server.log').read_text(errors='replace')
    assert re.search(r'lodChunkRenderDistanceRadius\s*=\s*256\b',(d/'client.toml').read_text())
    assert ast.literal_eval((d/'terrain-cache.txt').read_text())[0][1]>0 and 'FX HORIZON' in log and 'FX PASS' in log
    kg=int(re.search(r'Built Warhead .*?(\d+) kg',log)[1])
    start=int(re.search(r'FX DISTANCE .*?tick=(\d+)',log)[1])
    impact=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])-start
    a,r,edge=map(int,re.search(r'SCALE start (\d+) radius=(\d+) edge=(\d+) compact=false',server).groups())
    stop=int(re.search(r'SCALE complete (\d+)',server)[1])
    frames={int(f.stem[5:]):f for f in (d/'frames').glob('take-*.png')}
    takes=json.loads((d/'takes.json').read_text())
    last=-1
    clips=[]
    for name in ['blast','overhead','orbit']:
        lo,hi=takes[name]
        keys=sorted(t for t in frames if max(last+1,lo)<=t<=hi)
        assert len(keys)>25 and (name=='blast' or keys[0]+start>stop)
        clips.append(keys)
        last=hi
    print(kg,r,edge,'sweep',stop-a,'ticks',[(k[0],k[-1],len(k)) for k in clips],flush=True)
    return kg,r,edge,impact,frames,clips

def draw(frame,kg,info,right):
    strip=Image.new('RGB',(1280,72),'#111920')
    pen=ImageDraw.Draw(strip)
    pen.rectangle((25,18,29,54),fill=amber)
    pen.text((48,34),str(kg)+' kg',font=bold,fill=amber,anchor='lm')
    pen.text((166,35),info,font=small,fill=ink,anchor='lm')
    pen.text((1252,35),right,font=label,fill=steel,anchor='rm')
    video.stdin.write(np.asarray(strip)[:,:,::-1].tobytes())
    video.stdin.write(frame.tobytes())

def clip(keys,lo,hi,step,info,right):
    prev=None
    for t in range(lo,hi,step):
        i=bisect.bisect_left(keys,t)
        k=min(keys[max(i-1,0):i+1],key=lambda v:abs(v-t))
        if k!=prev:
            image=cv2.imread(str(frames[k]))
            assert image.shape==(720,1280,3)
            prev=k
        draw(image,kg,info,right)

shots=sorted(source(p) for p in sys.argv[1:])
assert shots
cmd=['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','bgr24','-s','1280x792','-r','20',
     '-i','-','-c:v','libx264','-threads','6','-crf','16','-preset','fast','-pix_fmt','yuv420p','-movflags','+faststart',str(output)]
with subprocess.Popen(cmd,stdin=subprocess.PIPE) as video:
    # Give viewers a warning before the first high-intensity frame.
    intro=Image.new("RGB",(1280,792),"#111920")
    pen=ImageDraw.Draw(intro)
    pen.text((60,235),"DOOMSDAY FOUNDRY     /     0.4.26",font=label,fill=amber)
    pen.text((56,278),"Blast comparison",font=ImageFont.truetype("segoeuib.ttf",62),fill=ink)
    pen.text((60,390),"Same seed and location    /    Y 90    /    Distant Horizons at 256 chunks",font=bold,fill=steel)
    pen.text((60,485),"Intense flashes ahead",font=bold,fill=amber)
    introdata=np.asarray(intro)[:,:,::-1].tobytes()
    for _ in range(70):video.stdin.write(introdata)
    for kg,r,edge,hit,frames,(blast,top,orbit) in shots:
        distance=365 if kg<=10 else 750 if kg<=24 else 2200
        clip(blast,hit-56,hit+135,1,f'{distance:,} blocks away    /    Real time','DISTANT HORIZONS     256 CHUNKS')
        clip(blast,hit+135,min(hit+555,blast[-1]),3,'Cloud rise    /    3x','DISTANT HORIZONS     256 CHUNKS')
        clip(blast,hit+555,blast[-1]-4,8,'Cloud dispersal    /    8x','DISTANT HORIZONS     256 CHUNKS')
        title=f'Scorch radius    {r:,} blocks' if r else 'No continuous scorch ring'
        clip(top,top[0]+3,top[-1]-2,1,title,'AFTERMATH     /     OVERHEAD')
        clip(orbit,orbit[0]+6,min(orbit[-1]-3,orbit[0]+236),1,f'Outer damage radius    {edge:,} blocks','AFTERMATH     /     FLYOVER')
    if len(shots)==3:
        # Preserve the game images and give the changing overhead zoom a common scale below.
        panel=Image.new('RGB',(1280,792),'#111920')
        pen=ImageDraw.Draw(panel)
        pen.text((30,36),'After the terrain settles',font=bold,fill=ink,anchor='lm')
        pen.text((1250,36),'OVERHEAD VIEWS AT DIFFERENT HEIGHTS',font=label,fill=steel,anchor='rm')
        for i,(kg,r,edge,hit,frames,(_,top,_)) in enumerate(shots):
            x=20+i*420
            with Image.open(frames[top[len(top)//2]]) as src:
                panel.paste(src.crop((280,0,1000,720)).resize((400,400),Image.Resampling.LANCZOS),(x,77))
            pen.text((x+200,513),str(kg)+' kg',font=bold,fill=amber,anchor='mm')
        pen.text((30,560),'Outer damage radius in blocks',font=small,fill=steel)
        for i,(kg,r,edge,*rest) in enumerate(shots):
            y=628+i*54
            pen.text((30,y),str(kg)+' kg',font=label,fill=ink,anchor='lm')
            length=round(edge*1000/max(s[2] for s in shots))
            pen.rectangle((140,y-5,140+length,y+5),fill=amber)
            pen.text((160+length,y),str(edge),font=label,fill=ink,anchor='lm')
        data=np.asarray(panel)[:,:,::-1].tobytes()
        for _ in range(140):video.stdin.write(data)
if video.returncode:raise RuntimeError('encode failed')
print(output)
