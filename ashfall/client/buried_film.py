"""Cut three underground or airborne recordings. Align OpenAL audio with the captured cue."""
from pathlib import Path
import sys, json, re, subprocess, bisect, ast
import numpy as np
from scipy.signal import correlate
from PIL import Image,ImageDraw,ImageFont
import cv2

out=Path('build/ashfall')
air=sys.argv[1:2]==['--air']
if air:sys.argv.pop(1)
kind='Airbursts' if air else 'Underground'
video=out/f'DoomsdayFoundry-0.4.35-{kind}.mp4'
def font(n,bold=True):
    return ImageFont.truetype('segoeuib.ttf' if bold else 'segoeui.ttf',n)
headline=font(30)
small=font(21,False)
meta=font(18)
ink='#f7f4ed'
amber='#ffb554'
dim='#b5c4ce'
night='#101a23'
titles=['Low airburst','High airburst','Extreme airburst'] if air else ['Contained','Partial venting','Surface breakthrough']
def pcm(file):
    data=subprocess.check_output(['ffmpeg','-v','error','-i',str(file),'-f','f32le','-ar','48000','-ac','2','-'])
    return np.frombuffer(data,'<f4').reshape(-1,2)
ref=pcm(Path('ashfall/sounds/rumble.ogg'))[::4,0]
def source(d,case):
    server=(d/'server.log').read_text(errors='replace')
    client=(d/'client.log').read_text(errors='replace')
    if air:
        y,ground,x,z=map(int,re.search(r'BURIAL site (-?\d+) ground=(-?\d+) x=(-?\d+) z=(-?\d+)',server).groups())
        assert (x,z,ground)==(0,365,63) and y-ground==[0,16,96,224][case]
        assert f'outlet=Point[x={x}, y={y}, z={z}]' in server
    assert f'BURIAL outcome {case+3 if air else case} kg=64 ' in server and 'BURIAL cleared' in server
    assert re.search(r'lodChunkRenderDistanceRadius\s*=\s*256\b',(d/'client.toml').read_text())
    assert 'FX HORIZON' in client and 'FX PASS' in client and 'FX disabled' not in client
    assert ast.literal_eval((d/'terrain-cache.txt').read_text())[0][1]>0
    hit=int(re.search(r'FX SCALE .*?tick=(\d+)',client)[1])-int(re.search(r'FX DISTANCE .*?tick=(\d+)',client)[1])
    takes=json.loads((d/'takes.json').read_text())
    frames={int(f.stem[5:]):f for f in (d/'frames').glob('take-*.png')}
    audio=pcm(d/'game.wav')
    mono=audio[::4].mean(axis=1)
    corr=correlate(mono,ref,mode='valid')
    cue=int(np.argmax(corr))
    quality=corr[cue]/(np.linalg.norm(mono[cue:cue+len(ref)])*np.linalg.norm(ref))
    print(case,hit,takes,'audio',cue/12000,'match',quality,flush=True)
    assert quality>.035
    return hit,takes,frames,audio,cue*4

intro=Image.new('RGB',(1280,800),night)
g=ImageDraw.Draw(intro)
g.rectangle((72,162,80,378),fill=amber)
g.text((107,155),'DOOMSDAY FOUNDRY     /     0.4.35',font=font(25),fill=amber)
g.text((102,208),'Airburst comparison' if air else 'Underground detonations',font=font(76),fill=ink)
g.text((108,330),'64 kg     /     Same world seed     /     Distant Horizons at 256 chunks',font=font(29,False),fill=dim)
for i,t in enumerate(titles):
    x=[108,430,816][i]
    g.text((x,500),f'0{i+1}',font=font(22),fill=amber)
    g.text((x,537),t,font=headline,fill=ink)
g.text((108,696),'Intense flashes, camera shake and loud sounds',font=font(24),fill=amber)
assert len(sys.argv)==4
sound=[np.zeros((80*2400,2),dtype='f4')]
scratch=video.with_suffix('.silent.mp4')
command=['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','bgr24','-s','1280x800','-r','20','-i','-',
         '-an','-c:v','libx264','-crf','16','-preset','veryfast','-threads','5','-pix_fmt','yuv420p',str(scratch)]
angles=[]
with subprocess.Popen(command,stdin=subprocess.PIPE) as proc:
    title=np.asarray(intro)[:,:,::-1].tobytes()
    for _ in range(80):proc.stdin.write(title)
    for case,path in enumerate(sys.argv[1:],1):
        hit,takes,frames,audio,cue=source(Path(path),case)
        captions={'blast':['Observation tunnel','Vented shaft','Surface view'][case-1],
                  'inside':'Cavity   /   Night vision','land':'Surface after detonation','over':'Overhead view'}
        if air:
            h=[0,16,96,224][case]
            captions['blast']=f'Y={63+h}    /    {h} blocks above surface'
            angles.append((hit,frames))
            captions['land']='Surface after detonation'
        for name,(lo,hi) in takes.items():
            if case==2 and name=="inside":continue
            if name=='blast':
                lo=max(lo,hit-65)
                hi=min(hi,hit+([0,590,590,360] if air else [0,213,396,650])[case])
                assert lo<hit<hi-100
            else:
                lo+=5
                hi=min(hi-3,lo+74)
            keys=sorted(k for k in frames if lo-3<=k<=hi+3)
            assert len(keys)>12
            print(name,lo,hi,'max gap',max(b-a for a,b in zip(keys,keys[1:])),flush=True)
            samples=(hi-lo+1)*2400
            start=cue+(lo-hit)*2400
            track=audio[start:start+samples].copy()
            if len(track)<samples:track=np.pad(track,((0,samples-len(track)),(0,0)))
            track[:3600]*=np.linspace(0,1,3600)[:,None]
            track[-7200:]*=np.linspace(1,0,7200)[:,None]
            sound.append(track)
            header=Image.new('RGB',(1280,80),night)
            g=ImageDraw.Draw(header)
            g.text((30,39),f'0{case}  /  03',font=meta,fill=amber,anchor='lm')
            g.text((138,37),titles[case-1],font=headline,fill=ink,anchor='lm')
            g.text((584,39),captions[name],font=small,fill=dim,anchor='lm')
            g.text((1250,39),'64 kg    /    DH 256',font=meta,fill=amber,anchor='rm')
            for t in range(lo,hi+1):
                i=bisect.bisect_left(keys,t)
                key=min(keys[max(0,i-1):i+1],key=lambda k:abs(k-t))
                frame=cv2.imread(str(frames[key]))
                assert frame.shape==(720,1280,3)
                bar=header.copy()
                b=ImageDraw.Draw(bar)
                if name=='blast':
                    b.text((1035,39),f'T{(t-hit)/20:+.1f} s',font=meta,fill=ink,anchor='rm')
                b.rectangle((0,77,int(1279*(t-lo)/(hi-lo)),79),fill=amber)
                proc.stdin.write(np.asarray(bar)[:,:,::-1].tobytes())
                proc.stdin.write(frame.tobytes())
    if air:
        # Replay the same captured ticks in synchronized crops. Use one rumble track.
        banner=Image.new('RGB',(1280,80),night)
        draw=ImageDraw.Draw(banner)
        for index,h in enumerate([16,96,224]):
            x=214+426*index
            draw.text((x,24),titles[index],font=small,fill=ink,anchor='mm')
            draw.text((x,52),f'+{h} blocks',font=meta,fill=amber,anchor='mm')
        length=340
        clip=audio[cue-20*2400:cue+(length-20)*2400].copy()
        clip[:3600]*=np.linspace(0,1,3600)[:,None]
        clip[-14400:]*=np.linspace(1,0,14400)[:,None]
        sound.append(clip)
        for t in range(-20,length-20):
            panes=[]
            for start,files in angles:
                k=min(files,key=lambda i:abs(i-start-t))
                panes.append(cv2.imread(str(files[k]))[:,428:852])
            divider=np.full((720,4,3),25,dtype='uint8')
            proc.stdin.write(np.asarray(banner)[:,:,::-1].tobytes())
            proc.stdin.write(np.hstack((panes[0],divider,panes[1],divider,panes[2])).tobytes())
if proc.returncode:raise RuntimeError('encoder')
a=np.concatenate(sound)
assert abs(a).max()>0
a*=.91/abs(a).max()
subprocess.run(['ffmpeg','-v','error','-y','-i',str(scratch),'-f','f32le','-ar','48000','-ac','2','-i','-',
    '-c:v','copy','-c:a','aac','-b:a','192k','-movflags','+faststart',str(video)],input=a.astype('<f4').tobytes(),check=True)
scratch.unlink()
print(video,len(a)/48000)
