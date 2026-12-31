"""Render midnight replays at four horizontal distances. Pass the report folders in ascending order."""
from pathlib import Path
import sys, re, bisect, subprocess, json,ast
from PIL import Image,ImageFont,ImageDraw
import cv2,numpy as np
base=Path('build/ashfall')
views=[500,1200,2200,3600]
if len(sys.argv)!=5:raise SystemExit('Usage: night_views.py <500> <1200> <2200> <3600>')
reports=dict(zip(views,map(Path,sys.argv[1:])))
versions={re.search(r'ashfallfx ([0-9.]+)',(p/'client.log').read_text(errors='replace'))[1] for p in reports.values()}
assert len(versions)==1
version=versions.pop()
samples={}
def font(n,bold=False):return ImageFont.truetype('segoeuib.ttf' if bold else 'segoeui.ttf',n)
navy='#101921';light='#f4f6f8';steel='#b3c8d5';gold='#ffbf67'
def file(d):return base/f'DF-Night-64kg-{d}.mp4'
def intro(d,slow=False):
    cross=d=='Distances'
    w,h=(1920,1164) if cross else (1280,776)
    m=w/1280
    card=Image.new('RGB',(w,h),navy)
    g=ImageDraw.Draw(card)
    def line(x,y,words,size,tint,b=False):g.text((round(m*x),round(m*y)),words,font=font(round(m*size),b),fill=tint,anchor='lm')
    line(72,187,f'DOOMSDAY FOUNDRY     /     {version}',23,gold,True)
    line(68,268,'64 kg    /    Four distances' if cross else f'64 kg    /    {d:,} blocks',61,light,True)
    speed='1/8 speed' if slow else 'Real time'
    line(72,340,f'Distant Horizons    /    256 chunks       •       Midnight       •       {speed}',27,steel)
    line(72,428,'500       /       1,200       /       2,200       /       3,600 blocks' if cross else f'Camera Y {int(100+.24*d)}       /       Detonation Y 90',32,light,True)
    line(72,483,'Horizontal distance from ground zero',23,steel)
    line(72,606,'Intense flashes ahead',25,gold,True)
    return card
def label(d,t):
    bar=Image.new('RGB',(1280,56),navy)
    g=ImageDraw.Draw(bar)
    g.rectangle((20,14,24,42),fill=gold)
    g.text((44,27),f'{d:,} blocks',fill=light,font=font(28,True),anchor='lm')
    g.text((300,28),f'Y {int(100+.24*d)}',fill=steel,font=font(23),anchor='lm')
    g.text((644,28),'64 kg     /     DH 256',font=font(23,True),fill=steel,anchor='mm')
    sec=abs(t)/20
    g.text((1256,27),f"T{'+' if t>=0 else '-'}{int(sec//60):02d}:{sec%60:05.2f}",font=ImageFont.truetype('consolab.ttf',27),fill=gold,anchor='rm')
    return np.array(bar)[:,:,::-1].tobytes()
def render(d):
    folder=reports[d]
    r=lambda name:(folder/name).read_text(errors='replace')
    client=r('client.log');server=r('server.log')
    assert 'to 18000 tick(s)' in server
    assert int(r('distance.txt'))==d and 'SCALE payload 64' in server
    assert 'radius=2034 edge=2712 compact=false' in server
    assert re.search(r'lodChunkRenderDistanceRadius\s*=\s*256\b',r('client.toml'))
    assert ast.literal_eval(r('terrain-cache.txt'))[0][1]>0 and 'FX HORIZON' in client and 'FX PASS' in client
    life=int(re.search(r'FX SCALE .*?life=(\d+)',client)[1])
    assert 'FX DISTANCE 24 ' in client
    hit=int(re.search(r'FX SCALE .*?tick=(\d+)',client)[1])-int(re.search(r'FX DISTANCE .*?tick=(\d+)',client)[1])
    lo,hi=json.loads(r('takes.json'))['blast']
    frames={int(f.stem[5:])-hit:f for f in (folder/'frames').glob('take-*.png') if lo<=int(f.stem[5:])<=hi}
    keys=sorted(frames)
    samples[d]=frames
    print(d,folder.name,hit,len(keys),keys[0],keys[-1],sorted([(b-a,a,b) for a,b in zip(keys,keys[1:])],reverse=True)[:4],flush=True)
    assert keys[0]<=-80 and keys[-1]>=life-2
    assert max(b-a for a,b in zip(keys,keys[1:]))<=24
    cmd=['ffmpeg','-loglevel','error','-y','-f','rawvideo','-pix_fmt','bgr24','-s','1280x776','-r','20','-i','-','-threads','5','-c:v','libx264','-preset','veryfast','-crf','15','-pix_fmt','yuv420p','-movflags','+faststart',str(file(d))]
    from functools import lru_cache
    @lru_cache(3)
    def get(k):
        a=cv2.imread(str(frames[k]))
        assert a.shape==(720,1280,3)
        return a
    with subprocess.Popen(cmd,stdin=subprocess.PIPE) as p:
        start=np.array(intro(d))[:,:,::-1].tobytes()
        for _ in range(60):p.stdin.write(start)
        for t in range(-80,life):
            i=bisect.bisect_left(keys,t)
            if t in frames:im=get(t)
            elif i==len(keys):im=get(keys[-1])
            else:
                a,b=keys[i-1],keys[i]
                if a<0<=b:im=get(a if t<0 else b)
                else:
                    u=(t-a)/(b-a)
                    im=cv2.addWeighted(get(a),1-u,get(b),u,0)
            p.stdin.write(label(d,t));p.stdin.write(im.tobytes())
    assert p.returncode==0
def mosaic(slow=False):
    inputs=[]
    for d in views:inputs.extend(['-i',str(file(d))])
    title=base/'night-title.png'
    intro('Distances',slow).save(title)
    timing='trim=start_frame=130:end_frame=201,setpts=8*(PTS-STARTPTS),fps=20' if slow else 'trim=start_frame=60,setpts=PTS-STARTPTS'
    graph=''.join(f'[{j}:v]{timing},scale=960:582:flags=lanczos[v{j}];' for j in range(4))
    graph+='[v0][v1][v2][v3]xstack=inputs=4:layout=0_0|960_0|0_582|960_582:shortest=1,format=yuv420p[grid];[4:v]trim=end_frame=60,setpts=PTS-STARTPTS,format=yuv420p[title];[title][grid]concat=n=2:v=1:a=0[out]'
    subprocess.run(['ffmpeg','-v','error','-y',*inputs,'-loop','1','-framerate','20','-i',str(title),'-filter_complex',graph,'-map','[out]','-c:v','libx264','-threads','10','-crf','16','-preset','fast','-movflags','+faststart',str(file('Flash' if slow else 'Distances'))],check=True)

def lighting():
    # Unmodified game frames at matching ticks, no color correction or interpolated samples.
    common=set.intersection(*(set(s) for s in samples.values()))
    times=[min(common,key=lambda k:abs(k-t)) for t in (-20,2,30)]
    assert times[0]<0 and 0<times[1]<=4 and abs(times[2]-30)<=2
    panel=Image.new('RGB',(2880,2456),navy)
    pen=ImageDraw.Draw(panel)
    for j,t in enumerate(times):
        pen.text((24+j*960,39),f'T{t/20:+.2f} s',font=font(34,True),fill=light,anchor='lm')
    for i,d in enumerate(views):
        y=80+i*594
        pen.text((24,y+25),f'{d:,} blocks    /    Y {int(100+.24*d)}',font=font(29,True),fill=gold,anchor='lm')
        for j,t in enumerate(times):
            with Image.open(samples[d][t]) as frame:
                panel.paste(frame.resize((960,540),Image.Resampling.LANCZOS),(960*j,y+54))
    panel.save(base/'DF-Night-64kg-Lighting.png')

for d in views:render(d)
lighting()
mosaic()
mosaic(slow=True)
