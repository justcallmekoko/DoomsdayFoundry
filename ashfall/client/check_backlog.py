"""Validate an overhead stress recording and render its checkpoints."""
import bisect,re,subprocess,sys
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
from validate_capture import validate,lifetime
life=lifetime(200)

d=Path(sys.argv[1])
validate(d,20,200,'backlog')
log=(d/'client.log').read_text(errors='replace')
offset=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])-int(re.search(r'FX DISTANCE .*?tick=(\d+)',log)[1])
frames={int(p.stem[5:])-offset:p for p in (d/'frames').glob('shot-*.png')}
keys=sorted(frames)
samples=[(int(t),int(float(r))) for t,r in re.findall(r'FX TERRAIN age=(\d+) done=([\d.]+)',log)]
font=ImageFont.truetype("consolab.ttf",21)
out=d/'Terrain-check.mp4'
cmd=['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','rgb24','-s','1280x720','-r','20',
     '-i','-','-c:v','libx264','-crf','17','-preset','veryfast','-pix_fmt','yuv420p','-movflags','+faststart',str(out)]
with subprocess.Popen(cmd,stdin=subprocess.PIPE) as enc:
    for start,end,step,caption in [
        (-45,224,1,'Wave crossing   /   257 blocks west'),
        (225,life-166,20,'Terrain queue paused   /   20x'),
        (life-166,life+135,3,f'Cloud expires at tick {life}   /   3x'),
        (life+135,min(keys[-1],life+935),6,'Terrain queue resumed   /   6x')]:
        for t in range(start,end,step):
            with Image.open(frames[keys[bisect.bisect_right(keys,t)-1]]) as f:
                im=f.convert('RGB')
            draw=ImageDraw.Draw(im,'RGBA')
            draw.rectangle((25,25,610,106),fill=(10,15,22,220))
            draw.text((42,36),caption,font=font,fill='#ffcc59')
            readout=f'Tick {t:4d}'
            if samples[0][0]<=t<=samples[-1][0]:
                radius=next(n for age,n in reversed(samples) if age<=t)
                readout+=f'   /   Server cleared through {radius} blocks'
            draw.text((42,69),readout,font=font,fill='white')
            enc.stdin.write(im.tobytes())
    enc.stdin.close()
    if enc.wait():raise RuntimeError('encoding failed')
print(out)
