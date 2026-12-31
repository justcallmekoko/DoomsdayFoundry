"""Compare synchronized 20 kg shots at the 750-block camera."""
import re, subprocess, sys
from pathlib import Path
import numpy as np
import cv2
from PIL import Image, ImageDraw, ImageFont

def load(report):
    log=(report/'client.log').read_text(errors='replace')
    start=int(re.search(r'FX DISTANCE 24 tick=(\d+)',log)[1])
    hit=int(re.search(r'FX SCALE 1\.971\d+ tick=(\d+)',log)[1])-start
    assert 'FX HORIZON' in log
    assert re.search(r'lodChunkRenderDistanceRadius\s*=\s*256\b',(report/'client.toml').read_text())
    return {int(p.stem[5:])-hit:p for p in (report/'frames').glob('take-*.png')}

def frame(movie,age):
    t=min(movie,key=lambda k:abs(k-age))
    image=cv2.imread(str(movie[t]))
    assert image.shape==(720,1280,3)
    return image

def header(left,right):
    strip=Image.new('RGB',(1920,78),'#111920')
    pen=ImageDraw.Draw(strip)
    for x,title in ((28,left),(988,right)):
        pen.text((x,37),title,font=font,fill='#ffbe64',anchor='lm')
    return np.asarray(strip)[:,:,::-1]

old,new=map(load,map(Path,sys.argv[1:]))
font=ImageFont.truetype('segoeuib.ttf',28)
out=Path('build/ashfall/DoomsdayFoundry-0.4.27-Glow')
# Check the unshadowed foreground patch at the same age and camera.
def warmth(movie):
    values=[]
    for age in range(56,90,6):
        patch=frame(movie,age)[452:502,386:520].astype(float)
        values.append((patch[:,:,2]-patch[:,:,0]).mean())
    return np.median(values)
a,b=warmth(old),warmth(new)
print('Foreground red minus blue',a,b)
assert b>a+8
bar=header('Before     /     20 kg','After     /     20 kg')
cmd=['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','bgr24','-s','1920x618','-r','20','-i','-',
     '-c:v','libx264','-threads','4','-preset','fast','-crf','16','-pix_fmt','yuv420p','-movflags','+faststart',str(out)+'.mp4']
with subprocess.Popen(cmd,stdin=subprocess.PIPE) as video:
    for age in range(16,244):
        pair=np.hstack([cv2.resize(frame(m,age),(960,540),interpolation=cv2.INTER_AREA) for m in (old,new)])
        shot=np.vstack((bar,pair))
        if age==72:
            cv2.imwrite(str(out)+'.png',shot)
            for _ in range(60):video.stdin.write(shot.tobytes())
        video.stdin.write(shot.tobytes())
if video.returncode:raise RuntimeError('encode failed')
