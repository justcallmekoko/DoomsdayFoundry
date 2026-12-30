"""Render a distance guide from survey, wind, mobs, hurt and clear captures."""
import json, sys, re, subprocess, bisect, math
from pathlib import Path
from functools import lru_cache
import numpy as np
import cv2
from PIL import Image, ImageDraw, ImageFont

survey,wind,near,mid,far=folders=[Path(p) for p in sys.argv[1:]]
files={p:{int(f.stem[5:]):f for f in (p/'frames').glob('*.png')} for p in folders}
keys={p:sorted(m) for p,m in files.items()}
@lru_cache(None)
def t0(p):
    log=(p/'client.log').read_text(errors='replace')
    return int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])-int(re.search(r'FX DISTANCE .*?tick=(\d+)',log)[1])
def sample(p):
    log=(p/'server.log').read_text(errors='replace')
    rows=[{} for _ in range(5)]
    for i,t,h in re.findall(r'MOB (\d+) age=(\d+) hp=([\d.]+)',log):
        rows[int(i)][int(t)]=float(h)
    return rows
spans=json.loads((survey/'takes.json').read_text())
impact=t0(survey)
crater=spans['ground'][1]
scorch=spans['after'][1]
data={p:sample(p) for p in [near,mid,far]}
for p,mobs in data.items():
    print(p,[min(d.values()) for d in mobs])
    for d in mobs:
        lo,hi=min(d.values()),max(d.values())
        assert (lo==0 if p==near else 0<lo<hi if p==mid else lo==hi)
assert 'PLUME inner=1 outer=0' in (far/'server.log').read_text(errors='replace')
bg='#10191f';light='#f4f1e8';dim='#b0c2cb'
colors=['#ff9066','#ffbf62','#c2e293','#84d7df','#a6affa','#c5cdda','#9de8cc']
labels=['Crater','Scorch','Tree damage','Direct hits','Radiation','Ash east','Beyond ash']
radii=[75,371,494,494,569,6064,6081]
@lru_cache(None)
def font(s,b):
    try:return ImageFont.truetype('segoeuib.ttf' if b else 'segoeui.ttf',s)
    except OSError:return ImageFont.truetype('DejaVuSans-Bold.ttf' if b else 'DejaVuSans.ttf',s)
def text(draw,x,y,msg,s=24,color=light,b=False,anchor='lm'):
    draw.text((x,y),msg,font=font(s,b),fill=color,anchor=anchor)
def color(c):
    return tuple(bytes.fromhex(c[1:]))[::-1]
def bgr(im):
    return cv2.cvtColor(np.asarray(im),cv2.COLOR_RGB2BGR)
@lru_cache(None)
def panel(i,distance):
    im=Image.new('RGB',(320,720),bg);d=ImageDraw.Draw(im)
    text(d,24,33,'EFFECT LIMITS',21,light,True)
    text(d,296,33,'blocks',18,dim,False,'rm')
    cx,cy=160,189
    if i<5:
        for j in [4,2,1,0]:
            r=round(126*radii[j]/569)
            d.ellipse((cx-r,cy-r,cx+r,cy+r),fill=['#603b33','#463627','#2c403a',None,'#242d42'][j],outline=colors[j],width=2)
        px=cx+round(126*distance/569)
    else:
        d.ellipse((18,76,302,302),fill='#25323e',outline=colors[5],width=2)
        cx=75
        d.ellipse((54,168,96,210),outline=colors[4],width=2)
        px=cx+round(227*distance/6064)
        text(d,155,120,'WIND  →',18,light,True)
    d.line((cx,cy,px,cy),light,2)
    d.ellipse((cx-4,cy-4,cx+4,cy+4),fill=light)
    d.ellipse((px-7,cy-7,px+7,cy+7),fill=colors[i],outline=light,width=2)
    for j,(r,name,c) in enumerate(zip(radii,labels,colors)):
        y=362+51*j
        if j==i:d.rounded_rectangle((12,y-23,308,y+23),6,fill='#293942')
        d.rectangle((23,y-8,28,y+8),fill=c)
        text(d,41,y,name,21,c if j==i else light,j==i)
        text(d,295,y,f'{r:,}',22,c,True,'rm')
    return bgr(im)
@lru_cache(None)
def footer(i,title,detail,note):
    im=Image.new('RGB',(1600,180),bg);d=ImageDraw.Draw(im)
    text(d,36,29,'DOOMSDAY FOUNDRY     /     200 CRYSTALS     /     256 CHUNKS',20,dim,True)
    text(d,36,82,title,46,colors[i],True)
    text(d,36,139,detail,28)
    text(d,1567,34,note,22,light,True,'rm')
    return bgr(im)
@lru_cache(None)
def hpbar(vals):
    im=Image.new('RGB',(680,85),bg);d=ImageDraw.Draw(im)
    for j,(name,v) in enumerate(zip(['PIG','BEE 1','SHEEP','BEE 2','COW'],vals)):
        x=68+j*136
        text(d,x,15,name,17,dim,True,'mm')
        text(d,x,47,f'{v:.2f} HP',22,light,True,'mm')
        d.rectangle((x-52,71,x+52,76),fill='#394651')
        cap=8 if j==2 else 10
        if v:d.rectangle((x-52,71,x-52+104*v/cap,76),fill=colors[2 if v==cap else 1])
    return bgr(im)
out=far.parent/'Effect-Borders.mp4'
writer=subprocess.Popen(['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','bgr24','-s','1600x900','-r','20','-i','pipe:0','-an','-c:v','libx264','-crf','16','-threads','6','-preset','veryfast','-pix_fmt','yuv420p','-movflags','+faststart',out],stdin=subprocess.PIPE)
def clip(p,a,b,i,dist,title,detail,note,repeat=1,rings=False):
    canvas=np.empty((900,1600,3),dtype=np.uint8)
    canvas[:720,1280:]=panel(i,dist)
    canvas[720:]=footer(i,title,detail,note)
    view=canvas[:720,:1280]
    times=keys[p]
    assert min(times)<=a<b<=max(times)+1
    for t in range(a,b):
        idx=bisect.bisect_right(times,t)-1
        view[:]=cv2.imread(str(files[p][times[idx]]))
        if rings:
            for j in [0,1,2,4]:
                r=round(radii[j]*360/(math.tan(math.radians(35))*465))
                for angle in range(0,360,6):
                    cv2.ellipse(view,(640,360),(r,r),0,angle,angle+4,(12,20,20),5,cv2.LINE_AA)
                    cv2.ellipse(view,(640,360),(r,r),0,angle,angle+4,color(colors[j]),2,cv2.LINE_AA)
            cv2.drawMarker(view,(640,360),(255,255,255),cv2.MARKER_CROSS,23,2)
        if p in data and i in (2,3):
            tick=t-t0(p)
            vals=[]
            for j in [2,4,1,3,0]:
                d=data[p][j]
                vals.append(d[min(max(tick,min(d)),max(d))])
            canvas[790:875,900:1580]=hpbar(tuple(vals))
        pos=(t-a+1)/(b-a)
        canvas[894:900,:round(1600*pos)]=color(colors[i])
        buf=canvas.tobytes()
        for _ in range(repeat):writer.stdin.write(buf)
def animals(p,tick,i,dist,title,detail):
    at=t0(p)+tick
    clip(p,at-88,at+66,i,dist,title,detail,'WAVE ARRIVAL   /   GAME SPEED')
    clip(p,at-14,at+24,i,dist,title,detail,'REPLAY   /   0.25× SPEED',4)
clip(survey,0,min(95,spans['before'][1]),0,0,'Before impact','The rings show approximate limits on level ground. Terrain and cover change the result.','OVERHEAD   /   FLASH AHEAD',rings=True)
clip(survey,impact-52,impact+248,0,0,'Ground zero','The blast starts here. The shockwave moves outward at 40 blocks per second.','AERIAL   /   GAME SPEED')
clip(survey,crater-125,crater-1,0,0,'The crater','The inner 75 blocks can be excavated. Water and resistant blocks break up the rim.','AFTERMATH   /   FROM THE NORTH')
clip(survey,scorch-109,scorch,1,371,'371 blocks   /   Scorch edge','Beyond the orange ring, patches of soil and trees can survive.','OVERHEAD   /   APPROXIMATE RADII',rings=True)
clip(mid,620,742,1,371,'Where the scorch stops','Scorched ground is on the right. To the left, patches of green survive.','FOREST   /   EASTERN EDGE')
animals(near,199,2,398,'398 blocks   /   Trees break','All five animals die as the trees come down.')
animals(mid,226,3,450,'450 blocks   /   Injured','All five survive the hit. Watch the sheep and the bees.')
animals(far,254,3,510,'510 blocks   /   No direct hit','Direct damage ends at 494 blocks. All five keep full health.')
clip(far,t0(far)+300,t0(far)+366,4,510,'Still inside the radiation zone','Radiation extends to 569 blocks, another 75 blocks beyond direct damage.','FOREST   /   510 BLOCKS',2)
clip(wind,1945,2125,5,3200,'3,200 blocks east   /   Ash','The wind carries ash far beyond the radiation zone. The oval shows its maximum reach.','DOWNWIND   /   SEPARATE RUN')
clip(far,820,975,6,6081,'6,081 blocks east   /   Clear','17 blocks past the ash limit. No terrain damage, direct hit, radiation or ash reaches here.','OUTSIDE   /   EAST OF IMPACT')
writer.stdin.close()
assert writer.wait()==0
print(out)
