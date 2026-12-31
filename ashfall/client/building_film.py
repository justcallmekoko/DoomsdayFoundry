"""Render the structures capture with measured counts and recorded game audio."""
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
from scipy.io import wavfile
import cv2,numpy as np,subprocess,sys,json,re
d=Path(sys.argv[1]).resolve()
takes=json.loads((d/'takes.json').read_text())
log=(d/'server.log').read_text(errors='replace')
counts={}
for t,f,a,b,c in re.findall(r'WALLS (\d+) (\d+) \[(\d+), (\d+), (\d+)\]',log):
    counts[int(t),int(f)]=list(map(int,[c,b,a]))
assert counts[1,240]==counts[2,240]
assert all(counts[t,240]==counts[t,280] for t in range(1,5))
assert all(a>b>c for a,b,c in (counts[t,240] for t in range(1,5)))
assert all(x<y for x,y in zip(counts[3,240],counts[1,240]))
assert 'FX PASS' in (d/'client.log').read_text(errors='replace')
assert all(counts[i,0]==[198]*3 for i in range(1,5))
print(takes,[counts[i,240] for i in range(1,5)])
fps=20
rate,sound=wavfile.read(d/'game.wav')
assert rate==48000
cuts=[(4,0,128,'Full blast','80 blocks   /   Normal speed'),
      (4,300,380,'After impact','80 blocks   /   12 seconds later'),
      (1,82,287,'Aerial view','80 blocks   /   Surface sweep at 1/12 speed'),
      (2,84,280,'Ground view','80 blocks   /   Surface sweep at 1/12 speed'),
      (3,75,296,'Closer to impact','40 blocks   /   Surface sweep at 1/12 speed')]
audio=[]
for t,a,b,_,_ in cuts:
    start=round((takes[t-1][2]+a/fps)*rate)
    n=(b-a)*rate//fps
    part=sound[start:start+n].copy()
    assert len(part)==n
    ramp=np.linspace(0,1,4800)[:,None]
    part[:4800]*=ramp
    part[-4800:]*=ramp[::-1]
    audio.append(part)
mix=np.concatenate(audio)
mix*=min(8,.83/max(.001,float(np.abs(mix).max())))
wavfile.write(d/'mix.wav',rate,mix)
output=d.parent/'DoomsdayFoundry-0.4.24-Structures.mp4'
p=subprocess.Popen(['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','bgr24','-s','1280x864','-r','20','-i','-','-i',d/'mix.wav','-c:v','libx264','-crf','16','-preset','fast','-pix_fmt','yuv420p','-c:a','aac','-b:a','192k','-movflags','+faststart',output],stdin=subprocess.PIPE)
def font(size,bold=False):
    return ImageFont.truetype('segoeuib.ttf' if bold else 'segoeui.ttf',size)
def bars(title,right,index,status):
    bar=Image.new('RGB',(1280,144),'#10171e')
    draw=ImageDraw.Draw(bar)
    amber='#ffcd71'
    def line(x,y,s,size,color='white',anchor='lm',bold=False):
        draw.text((x,y),s,font=font(size,bold),fill=color,anchor=anchor)
    line(28,34,f'0{index}  /  05',20,amber,bold=True)
    line(146,33,title,30,bold=True)
    line(1248,34,right,22,'#e0e8ef','rm')
    if isinstance(status,str):line(640,106,status,23,'#fafafa','mm')
    else:
        for i,(name,v) in enumerate(zip(['Iron','Stone brick','Oak'],status)):
            x=212+428*i
            line(x,98,f'{name}    {v} / 198',22,anchor='mm',bold=True)
            draw.rectangle((x-142,122,x+142,126),fill='#384653')
            if v:draw.rectangle((x-142,122,x-142+284*v/198,126),fill=amber)
    return cv2.cvtColor(np.asarray(bar),cv2.COLOR_RGB2BGR)
for index,(t,a,b,title,right) in enumerate(cuts,1):
    start,end,_=takes[t-1]
    assert start+b<=end
    cache={}
    frame=None
    for i in range(a,b):
        path=d/'frames'/f'take-{start+i:08d}.png'
        if path.exists():frame=cv2.imread(str(path))
        if frame is None:frame=cv2.imread(str(min((d/'frames').glob('take-*.png'),key=lambda x:abs(int(x.stem[5:])-start-i))))
        if t!=4:status=counts[t,0] if i<124 else counts[t,240] if i>=222 else {1:'Surface sweep only    /    Flash and crater disabled',2:'Watch the roof edges and the blocks over each doorway.',3:'At half the distance, even the iron roof gives way.'}[t]
        if t==4:status=counts[t,240] if i>=300 else 'Bright flash ahead    /    Three buildings, 198 blocks each' if i<52 else 'Iron on the left, stone brick in the center and oak on the right'
        key=str(status)
        if key not in cache:cache[key]=bars(title,right,index,status)
        bar=cache[key]
        p.stdin.write(np.concatenate([bar[:72],frame,bar[72:]]).tobytes())
p.stdin.close()
assert p.wait()==0
print(output)
