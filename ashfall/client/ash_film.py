"""Render the weather trial from the recorded game frames."""
from pathlib import Path
import subprocess
import sys
import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont

report=Path(sys.argv[1])
frames={int(p.stem[5:]):p for p in (report/'frames').glob('take-*.png')}
assert min(frames)<30 and max(frames)>700
# Fixed camera. Both before and after reloading, the strip should stay
# bright and the neighboring field should be mostly neutral gray.
for tick in (510,max(frames)-5):
    frame=cv2.imread(str(frames[min(frames,key=lambda t:abs(t-tick))]))
    ground=frame[410:680]
    assert (np.ptp(ground,axis=2)<25).mean()>.60, 'missing ash'
    assert (ground.min(axis=2)>200).mean()<.1, 'untinted ash'
    assert (frame[345:380,490:790].min(axis=2)>205).mean()>.15, 'snow lost its color'
out=report.parent/'DoomsdayFoundry-0.4.26-Ash.mp4'
font=ImageFont.truetype('segoeuib.ttf',25)
small=ImageFont.truetype('segoeui.ttf',23)
cmd=['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','bgr24','-s','1280x792','-r','20',
     '-i','-','-c:v','libx264','-preset','fast','-crf','17','-pix_fmt','yuv420p','-movflags','+faststart',str(out)]
with subprocess.Popen(cmd,stdin=subprocess.PIPE) as video:
    for t in [*range(min(frames),530),*range(max(frames)-48,max(frames)+1)]:
        if t in frames:
            frame=cv2.imread(str(frames[t]))
        header=Image.new('RGB',(1280,72),'#121a22')
        pen=ImageDraw.Draw(header)
        elapsed=max(0,min(900,(t-70)*3))
        caption=('Before ashfall' if t<70 else f'{elapsed//60:02}:{elapsed%60:02}   /   60x weather clock' if t<370
                 else 'After ashfall' if t<530 else 'After chunk reload')
        pen.text((25,34),'3 kg    /    Ash accumulation',font=font,fill='white',anchor='lm')
        pen.text((462,34),'White strip = ordinary snow',font=small,fill='#bed0dd',anchor='lm')
        pen.text((1255,34),caption,font=font,fill='#fac779',anchor='rm')
        pen.rectangle((0,68,1279*elapsed/900,71),fill='#fac779')
        video.stdin.write(np.asarray(header)[:,:,::-1].tobytes())
        video.stdin.write(frame.tobytes())
if video.returncode:raise RuntimeError('video encode failed')
print(out)
