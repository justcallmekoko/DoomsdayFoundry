"""Render the survival recording. Run after ASH_SCENE=workshop with ASH_PACK=1."""
import sys, re, subprocess, wave, bisect
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFont

d=Path(sys.argv[1]).resolve()
log=(d/'server.log').read_text(errors='replace')
assert log.count('FILM ORE')==4 and 'FILM END' in log
clock=int(re.search(r'FILM START (\d+)',log)[1])-1
base=int(re.search(r'FX DISTANCE .*?tick=(\d+)',(d/'client.log').read_text(errors='replace'))[1])
frames={int(f.stem[5:])+base-clock:f for f in (d/'frames').glob('take-*.png')}
keys=sorted(frames)
print(len(keys),keys[0],keys[-1])
assert keys[-1]>=2600
for start in range(46,240,60):
    chips=[]
    for tick in range(start,start+11):
        if tick not in frames:continue
        with Image.open(frames[tick]) as frame:
            r,g,b=np.asarray(frame.convert('RGB').crop((546,265,734,451)),dtype=np.int16).transpose(2,0,1)
        # Ignore the blue pickaxe and test only emerald-green flecks.
        assert ((g>r+28)&(g>b+25)&(g>80)&(r>18)).sum()<350, ('Emerald flash',tick)
        if tick>=start+4:chips.append(((r>75)&(g>80)&(r>b+39)&(g>b+49)).sum())
    assert chips and max(chips)>250, ('No fragments',start)
import zipfile, io
art=zipfile.ZipFile(d.parent/'DoomsdayFoundry-resources.zip')
chapters=[
(0,'Mine four uranium blocks','Diamond pickaxe   /   Two exposed veins','uranium'),
(245,'Raw uranium','4 blocks collected','uranium'),
(291,'Set up the workshop','Stand beside a crafting table. Vanilla supplies are stocked.',''),
(337,'Centrifuge','8 iron blocks, 4 pistons, 4 diamonds, 4 redstone blocks','centrifuge','craft centrifuge'),
(400,'Place the centrifuge','Leave clear ground three blocks ahead.','centrifuge','deploy centrifuge'),
(469,'Start a batch','4 raw uranium, 8 amethyst shards, 4 blaze powder','centrifuge','craft u235'),
(510,'Centrifuge running','60 seconds in game    /    10× speed','centrifuge'),
(1686,'Collect the canister','Repeat the command at the same machine.','crystal','craft u235'),
(1754,'Warhead','1 in-game canister, 1 Nether Star, 16 obsidian','warhead','craft warhead 1'),
(1824,'Frame','8 iron blocks, 8 gold ingots, 8 obsidian','frame','craft frame'),
(1894,'Engine','12 blaze rods, 4 iron blocks, 8 ender pearls','engine','craft engine'),
(1964,'Guidance unit','4 eyes of ender, 4 diamonds, 4 redstone blocks','guidance','craft guidance'),
(2034,'Rocket','Frame, engine and guidance unit','rocket','craft rocket'),
(2104,'Missile','Rocket and warhead','missile','craft missile'),
(2174,'Second guidance unit','The launch pad needs its own guidance unit.','guidance','craft guidance'),
(2244,'Launch pad','1 lodestone, 8 polished blackstone, 1 guidance unit, 8 iron blocks','pad','craft pad'),
(2310,'Place the launch pad','Clear a 3 × 3 area on level ground.','pad','deploy pad'),
(2400,'Launch from the pad','Target in the test world    /    400 blocks north','missile','launch missile 7 80 -405'),
(2464,'Liftoff','Tracking camera    /    Workshop resource pack','')]
steps=re.findall(r'FILM (\d+) (\d+) (.+)',log)
assert [c for _,_,c in steps]==[row[4] for row in chapters if len(row)>4]
assert int(steps[3][1])-int(steps[2][1])>=1200
assert all(int(game)-int(t)==clock for t,game,_ in steps)
ticks=[*range(0,510),*range(510,1686,10),*range(1686,2604)]
out=d.parent/'DoomsdayFoundry-Workshop.mp4'
def font(name,size):
    return ImageFont.truetype(name+'.ttf',size)
title=font('segoeuib',34)
small=font('segoeui',21)
mono=font('consolab',22)
label=font('consolab',18)
gold='#ffcc59'
def panel(row):
    t,name,desc,key,*cmd=row
    im=Image.new('RGBA',(1280,720))
    pen=ImageDraw.Draw(im)
    dark=(10,16,22,225)
    section='MINING' if t<291 else 'REFINING' if t<1754 else 'ASSEMBLY' if t<2174 else 'LAUNCH'
    if t==2464:
        pen.rectangle((30,30,389,74),fill=dark)
        pen.text((48,40),'DOOMSDAYFOUNDRY  /  LIFTOFF',font=mono,fill=gold)
        return im
    x=144 if key else 52
    pen.rectangle((30,30,x+max(285,pen.textlength(name,font=title))+30,130),fill=dark)
    pen.rectangle((30,30,35,130),fill=gold)
    if key:
        src={'uranium':'block/uranium' if t==0 else 'item/uranium','centrifuge':'block/control','pad':'block/pad_top'}.get(key,'item/'+key)
        icon=Image.open(io.BytesIO(art.read('assets/ashfall/textures/'+src+'.png'))).convert('RGBA')
        im.alpha_composite(icon.resize((72,72),Image.Resampling.NEAREST),(53,44))
    pen.text((x,45),'DOOMSDAYFOUNDRY  /  '+section,font=label,fill=gold)
    pen.text((x-1,70),name,font=title,fill='white')
    y=592 if cmd else 628
    pen.rectangle((30,y,74+max(pen.textlength(desc,font=small),pen.textlength('/df '+cmd[0],font=mono) if cmd else 0),688),fill=dark)
    pen.text((51,y+13),desc,font=small,fill='white')
    if cmd:pen.text((51,y+51),'/df '+cmd[0],font=mono,fill='#84eadd')
    return im
overlays={row[0]:panel(row) for row in chapters}
# Original sound effects, synchronized to the server events.
rate=44100
audio=np.zeros(len(ticks)*rate//20)
rng=np.random.default_rng(41)
def fx(tick,length,level,decay,width,hz=0):
    start=bisect.bisect_left(ticks,tick)*rate//20
    a=audio[start:start+round(length*rate)]
    t=np.arange(len(a))/rate
    h=np.cumsum(rng.standard_normal(len(t)+width))
    noise=(h[width:]-h[:-width])/np.sqrt(width)
    if hz:noise+=1.8*np.sin(2*np.pi*hz*t)
    a+=noise*level*np.exp(-t*decay)*np.minimum(1,t*130)*np.minimum(1,(length-t)*12)
fx(0,len(ticks)/20,.014,0,170)
for a in range(0,240,60):
    for swing in [23,29,35,41,47]:fx(a+swing,.2,.095,28,12,137)
    fx(a+47,.52,.11,6,4)
for a in [345,430,480,1690,1760,1830,1900,1970,2040,2110,2180,2250,2360]:
    fx(a+1,.27,.09,22,19,190)
    fx(a+3,.38,.054,16,4,874)
fx(480,7.5,.033,0,38,82)
fx(2460,7.3,.19,.32,210,47)
fx(2461,7.1,.09,.42,13)
sound=d/'foley.wav'
with wave.open(str(sound),'wb') as stream:
    stream.setparams((1,2,rate,0,'NONE','NONE'))
    stream.writeframes((np.tanh(audio)*30000).astype('<i2').tobytes())
cmd=['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','rgb24','-s','1280x720','-r','20','-i','-','-i',str(sound),'-c:v','libx264','-crf','16','-preset','veryfast','-pix_fmt','yuv420p','-c:a','aac','-b:a','160k','-movflags','+faststart',str(out)]
with subprocess.Popen(cmd,stdin=subprocess.PIPE) as enc:
    for i,t in enumerate(ticks):
        k=keys[bisect.bisect_right(keys,t)-1]
        with Image.open(frames[k]) as source:
            img=source.convert('RGB')
        overlay=overlays[max(a for a in overlays if a<=t)]
        img.paste(overlay,mask=overlay.getchannel('A'))
        pen=ImageDraw.Draw(img)
        pen.rectangle((0,716,1280*(i+1)/len(ticks),719),fill=gold)
        if 510<=t<1686:pen.rectangle((30,686,30+(t-480)/1200*372,690),fill='#84eadd')
        if i>=len(ticks)-15:img=img.point(lambda v:v*(len(ticks)-1-i)/15)
        enc.stdin.write(img.tobytes())
    enc.stdin.close()
    if enc.wait():raise RuntimeError('encoder failed')
print(out)
