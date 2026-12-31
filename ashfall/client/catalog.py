"""Photograph the real stacks, equipment and silo with the server pack."""
import json
import re
import time


def shoot(server,game,lab,client,report,waitfor):
    def send(cmd):
        print(cmd,file=server.stdin,flush=True)
    def frame(n):
        for _ in range(400):
            if (client/f'screenshots/frame-{n}.png').exists():return
            time.sleep(.1)
        raise RuntimeError(n)
    def page(i):
        marker=lab/'next'
        marker.write_text(str(i))
        marker.replace(lab/'catalog.now')
        waitfor(f'PAGE {i}',30)
    def exhibit(n,ids,titles):
        (lab/f'page{n}').write_text('\n'.join(ids))
        send('kill @e[type=minecraft:text_display]')
        for k,title in enumerate(titles):
            x=round(7.1-(k%5)*3.3,2)
            y=202 if k<5 else 198
            if n==1:
                send('summon item_display %s %s 7.5 '%(x,y)+json.dumps(dict(billboard='center',item_display='gui',
                    transformation=dict(scale=[2.18]*3,translation=[0.0]*3,left_rotation=[0.0,0.0,0.0,1.0],right_rotation=[0.0,0.0,0.0,1.0]))))
            send('summon text_display %s %s 7.5 '%(x,y-1.60)+json.dumps(dict(text=dict(text=title,color='white'),billboard='center',background=0,line_width=255)))
        time.sleep(.45)
        page(n)
    for cmd in ['time set noon','weather clear','gamemode spectator @a','tp @a 0.5 198 0.5 0 0']:
        send(cmd)
    time.sleep(2)
    send('fill -15 188 10 15 212 11 gray_concrete')
    send('fill -15 192 -1 15 193 10 deepslate_tiles')
    exhibit(1,'uranium crystal centrifuge counter receiver hood coat pants boots tainted'.split(),
            ['Raw uranium','U-235 (1 kg)','Centrifuge','Geiger counter','Early warning','Hazmat hood','Hazmat coat','Hazmat pants','Hazmat boots','Irradiated meat'])
    time.sleep(1)
    (client/'capture.now').touch()
    frame(90)
    exhibit(2,'uranium crystal centrifuge counter receiver hood coat pants boots antirad'.split(),
            ['Raw uranium','U-235 (1 kg)','Centrifuge','Geiger counter','Early warning','Hazmat hood','Hazmat coat','Hazmat pants','Hazmat boots','Anti-rad'])
    frame(142)
    exhibit(3,'frame engine guidance warhead rocket missile icbm mirv pad deck'.split(),
            ['Frame','Engine','Guidance','Warhead','Rocket','Missile','ICBM','MIRV','Launch pad','Pad deck'])
    frame(235)
    x,y,z=map(int,re.search(r'VAULT (-?\d+) (-?\d+) (-?\d+)',(report/'server.log').read_text(errors='replace')).groups())
    send(f'tp @a {x+.5} {y+2.6} {z-5.5} 0 17')
    time.sleep(2)
    page(4)
    frame(330)
    send(f'tp @a {x+5.8} {y+2} {z-3.2} 48 20')
    if game.wait(timeout=60):raise RuntimeError('catalog failed')
