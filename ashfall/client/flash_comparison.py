"""Compare rendered foreground brightness with a fixed pre-flash reference."""
import bisect
import re
import subprocess
import sys
from pathlib import Path

import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont

report = Path(sys.argv[1])
folder = Path(sys.argv[2]) if len(sys.argv) > 2 else report / 'frames'
log = (report / 'client.log').read_text(errors='replace')
assert '18000 tick' in (report / 'server.log').read_text(errors='replace')
impact = int(re.search(r'FX SCALE .*?tick=(\d+)', log)[1])
origin = int(re.search(r'FX DISTANCE .*?tick=(\d+)', log)[1])
frames = {int(p.stem[5:]) + origin - impact: p for p in folder.glob('shot-*.png')}
keys = sorted(frames)
assert min(keys) <= -20 and max(keys) >= 240
def read(t):
    return cv2.imread(str(frames[keys[bisect.bisect_right(keys,t)-1]]))

def brightness(frame):
    # Rec. 709 luma in the bottom third. Exclude sky, horizon and fireball.
    b,g,r,_ = cv2.mean(frame[480:720])
    return .2126*r + .7152*g + .0722*b

baseline = read(-20)
base = brightness(baseline)
samples = {t:brightness(read(t)) for t in range(-20,241)}
peak = max(samples,key=samples.get)
print('Baseline, peak tick, peak, 1s, 3s, 10s:',base,peak,samples[peak],samples[20],samples[60],samples[200],flush=True)
def font(size,bold=False):
    return ImageFont.truetype('segoeuib.ttf' if bold else 'segoeui.ttf',size)
bg='#0e171e'
text='#f7f4e9'
gold='#ffc274'
blue='#85d4da'
header=Image.new('RGB',(1920,78),bg)
draw=ImageDraw.Draw(header)
draw.text((32,37),'MIDNIGHT    /    6,081 BLOCKS EAST',font=font(28,True),fill=text,anchor='lm')
draw.text((1888,37),'200 CRYSTALS     /     256 CHUNKS     /     0.5× SPEED',font=font(24,True),fill=gold,anchor='rm')
def bgr(im):
    return cv2.cvtColor(np.asarray(im),cv2.COLOR_RGB2BGR)
canvas=np.empty((800,1920,3),np.uint8)
canvas[:78]=bgr(header)
canvas[78:618,:960]=cv2.resize(baseline,(960,540),interpolation=cv2.INTER_AREA)
out=report/'Midnight-comparison.mp4'
command=['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','bgr24','-s','1920x800','-r','20','-i','pipe:0',
         '-an','-c:v','libx264','-threads','3','-preset','veryfast','-crf','14','-pix_fmt','yuv420p','-movflags','+faststart',out]
with subprocess.Popen(command,stdin=subprocess.PIPE) as encoder:
    for t,value in samples.items():
        canvas[78:618,960:]=cv2.resize(read(t),(960,540),interpolation=cv2.INTER_AREA)
        footer=Image.new('RGB',(1920,182),bg)
        draw=ImageDraw.Draw(footer)
        for x,v,c,label in [(32,base,blue,'BEFORE   /   FIXED REFERENCE'),(992,value,gold,f'BLAST   /   {t/20:+.2f} s')]:
            draw.text((x,38),label,fill=c,font=font(26,True),anchor='lm')
            draw.text((x+896,38),f'{v:.1f} / 255',fill=text,font=font(29,True),anchor='rm')
            draw.rectangle((x,76,x+896,87),fill='#2e3b44')
            draw.rectangle((x,76,x+round(v/255*896),87),fill=c)
        draw.text((32,133),'Average screen brightness across the bottom third of each image',font=font(25),fill=text,anchor='lm')
        draw.text((1888,133),f'PEAK     {samples[peak]:.1f} / 255',font=font(25,True),fill=gold,anchor='rm')
        canvas[618:]=bgr(footer)
        encoder.stdin.write(canvas.tobytes()*2)
    encoder.stdin.close()
    if encoder.wait():
        raise RuntimeError('Comparison encode failed')
print(out)
