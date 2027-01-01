"""Cut real game captures at 20 fps, using the recorded game ticks."""
import ast, bisect, json, os, re, subprocess, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import cv2
import numpy as np

base=Path('build/ashfall')
single=len(sys.argv)==2
output=base/('DoomsdayFoundry-0.4.34-Full.mp4' if single else 'DoomsdayFoundry-0.4.34-Scale.mp4')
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
    kg=int((re.search(r'SCALE payload (\d+)',server) or re.search(r'Built Warhead .*?(\d+) kg',log))[1])
    start=int(re.search(r'FX DISTANCE .*?tick=(\d+)',log)[1])
    impact=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])-start
    a,r,edge=map(int,re.search(r'SCALE start (\d+) radius=(\d+) edge=(\d+) compact=false',server).groups())
    replay=(d/'distance.txt').is_file() and (d/'distance.txt').read_text()=='1200'
    if replay:assert single and kg==64
    stop=None if replay else int(re.search(r'SCALE complete (\d+)',server)[1])
    frames={int(f.stem[5:]):f for f in (d/'frames').glob('take-*.png')}
    takes=json.loads((d/'takes.json').read_text())
    if single:
        life=int(re.search(r'FX SCALE .*?life=(\d+)',log)[1])
        assert takes['blast'][1]>=impact+life-1
        for name in ('inner','detail'):
            if name in takes:assert stop is not None and takes[name][0]+start>stop
    last=-1
    clips=[]
    for name in (['blast'] if replay else ['blast','overhead','orbit']):
        lo,hi=takes[name]
        keys=sorted(t for t in frames if max(last+1,lo)<=t<=hi)
        assert len(keys)>25 and (name=='blast' or keys[0]+start>stop)
        if single and name=='blast':
            assert keys[0]<impact and keys[-1]>=impact+life-4
            assert max(b-a for a,b in zip(keys,keys[1:]))<=20,'Long capture stall'
        clips.append(keys)
        last=hi
    print(kg,r,edge,'sweep',stop-a if stop is not None else 'skipped','ticks',[(k[0],k[-1],len(k)) for k in clips],flush=True)
    if replay:clips.extend([[],[]])
    return kg,r,edge,impact,frames,clips

def survey(path):
    d=Path(path)
    server=(d/'server.log').read_text(errors='replace')
    original=(Path(sys.argv[1])/'server.log').read_text(errors='replace')
    signature=r'SCALE start [0-9]+ radius=[0-9]+ edge=[0-9]+ compact=false'
    if re.search(signature,server):
        assert re.search(signature,server)[0]==re.search(signature,original)[0]
    else:
        # Older probes logged the first zone before enabling survey mode.
        import gzip
        snapshot=Path(os.environ['ASH_REVISIT'])/'world/dimensions/minecraft/overworld/data/ashfall/world.dat'
        state=gzip.decompress(snapshot.read_bytes())
        born=re.search(r'SCALE start ([0-9]+)',original)[1]
        kg=re.search(r'SCALE payload ([0-9]+)',original)[1]
        assert (f'"born":{born},"crystals":{kg},').encode() in state
        assert b'"scars":[],"waves":[],"deferred":{},"blasts":[]' in state
    assert 'SCALE complete' in server and 'SCALE payload' not in server
    assert re.search(r'lodChunkRenderDistanceRadius\s*=\s*256\b',(d/'client.toml').read_text())
    assert ast.literal_eval((d/'terrain-cache.txt').read_text())[0][1]>0
    images={int(f.stem[5:]):f for f in (d/'frames').glob('take-*.png')}
    tables=json.loads((d/'takes.json').read_text())
    for name,(lo,hi) in tables.items():
        assert len([t for t in images if lo<=t<=hi])>=40
        assert cv2.imread(str(images[lo])).std(axis=(0,1)).max()>10,name
    return images,tables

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
        current=image
        if 0<i<len(keys) and keys[i]-keys[i-1]>2 and t<keys[i]:
            # Blend adjacent captured frames only across rendering stalls.
            a,b=keys[i-1],keys[i]
            w=(t-a)/(b-a)
            current=cv2.addWeighted(cv2.imread(str(frames[a])),1-w,cv2.imread(str(frames[b])),w,0)
        if os.getenv('ASH_AERIAL_REPORT') and right.endswith(('FLYOVER','RIDGE VIEW')):
            # Reframe the oblique shots below the far edge of the LOD square.
            current=cv2.resize(current[174:606,256:1024],(1280,720),interpolation=cv2.INTER_CUBIC)
        draw(current,kg,info(t) if callable(info) else info,right)

shots=sorted(source(p) for p in sys.argv[1:])
assert shots
replay=single and not shots[0][-1][1]
if replay:output=base/'DoomsdayFoundry-0.4.34-Close.mp4'
cmd=['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','bgr24','-s','1280x792','-r','20',
     '-i','-','-c:v','libx264','-threads','6','-crf','16','-preset','fast','-pix_fmt','yuv420p','-movflags','+faststart',str(output)]
with subprocess.Popen(cmd,stdin=subprocess.PIPE) as video:
    # Give viewers a warning before the first high-intensity frame.
    intro=Image.new("RGB",(1280,792),"#111920")
    pen=ImageDraw.Draw(intro)
    pen.text((60,235),"DOOMSDAY FOUNDRY     /     0.4.34",font=label,fill=amber)
    pen.text((56,278),"64 kg    /    Closer view" if replay else f"{shots[0][0]} kg    /    Blast and aftermath" if single else "Blast comparison",font=ImageFont.truetype("segoeuib.ttf",62),fill=ink)
    pen.text((60,390),"Y 90    /    Distant Horizons at 256 chunks",font=bold,fill=steel)
    pen.text((60,485),"Intense flashes ahead",font=bold,fill=amber)
    introdata=np.asarray(intro)[:,:,::-1].tobytes()
    for _ in range(70):video.stdin.write(introdata)
    for kg,r,edge,hit,frames,(blast,top,orbit) in shots:
        distance=365 if kg<=10 else 750 if kg<=24 else 2200
        if single:
            if replay:distance=1200
            def clock(t):
                age=(hit-t+19)//20 if t<hit else (t-hit)//20
                return f"{distance:,} blocks away    /    T{'+' if t>=hit else '-'}{age//60:02d}:{age%60:02d}"
            clip(blast,blast[0],blast[-1]+1,1,clock,'DISTANT HORIZONS     256 CHUNKS')
            if replay:continue
            takes=json.loads((Path(sys.argv[1])/'takes.json').read_text())
            if os.getenv('ASH_AERIAL_REPORT'):
                frames,takes=survey(os.environ['ASH_AERIAL_REPORT'])
                top,orbit=[sorted(t for t in frames if takes[k][0]<=t<=takes[k][1]) for k in ('overhead','orbit')]
            def aerial(name,title,caption):
                lo,hi=takes[name]
                keys=sorted(t for t in frames if lo<=t<=hi)
                clip(keys,keys[0]+3,keys[-1]-2,1,title,caption)
            if os.getenv('ASH_AERIAL_REPORT'):
                # The high camera sees beyond the requested LOD square at both edges.
                # Keep the center at native resolution beside the survey measurements.
                panel=Image.new("RGB",(400,720),"#19232d")
                pen=ImageDraw.Draw(panel)
                pen.text((34,57),'TERRAIN SURVEY',font=label,fill=amber)
                for i,(name,value) in enumerate([
                    ('Scorch radius',f'{r:,} blocks'),
                    ('Outer damage radius',f'{edge:,} blocks'),
                    ('Camera elevation','Y 3,600'),
                    ('Distant Horizons','256 chunks')]):
                    y=154+126*i
                    pen.text((34,y),name,font=small,fill=steel)
                    pen.text((34,y+30),value,font=bold,fill=ink)
                side=np.array(panel)[:,:,::-1]
                for k in top[3:-3]:
                    shot=cv2.imread(str(frames[k]))
                    draw(np.hstack((shot[:,200:1080],side)),kg,'After the terrain sweep','AFTERMATH     /     OVERHEAD')
            else:
                clip(top,top[0]+3,top[-1]-2,1,f'Scorch radius    {r:,} blocks','AFTERMATH     /     OVERHEAD')
            if 'inner' in takes:aerial('inner','Above ground zero','AFTERMATH     /     INNER AREA')
            clip(orbit,orbit[0]+6,min(orbit[-1]-3,orbit[0]+237),1,f'Outer damage radius    {edge:,} blocks','AFTERMATH     /     FLYOVER')
            if 'slant' in takes:aerial('slant','Across the damage zone','AFTERMATH     /     RIDGE VIEW')
            if 'detail' in takes:aerial('detail','Looking toward ground zero','AFTERMATH     /     LOW PASS')
            continue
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
