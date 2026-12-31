"""Disposable world. Gate the aerial view on all four damage queues."""
import time,json,os,re
def film(lab,client,report,server,game,waitfor,charge,life):
    assert os.getenv('ASH_DH') and os.getenv('ASH_LOD')=='256' and os.getenv('ASH_COMPACT')=='false'
    def send(*cmds):
        for cmd in cmds:print(cmd,file=server.stdin,flush=True)
    spans={}
    def take(name,seconds):
        flag=client/'record.now'
        previous=set((client/'screenshots').glob('take-*.png'))
        flag.touch()
        time.sleep(seconds)
        flag.unlink()
        time.sleep(.8)
        frames=sorted(set((client/'screenshots').glob('take-*.png'))-previous)
        if not frames:raise RuntimeError('No frames for '+name)
        spans[name]=[int(frames[0].stem[5:]),int(frames[-1].stem[5:])]
        (report/'takes.json').write_text(json.dumps(spans))
    (lab/'scale.now').touch()
    (client/'capture.now').touch()
    dist=365 if charge<=10 else 750 if charge<=24 else 2200
    send('gamerule minecraft:advance_time false','time set 10000','weather clear 10000','gamemode spectator @a',
         'forceload add 0 365','tp @a 0 220 365 0 90')
    time.sleep(12)
    view=f'tp @a 0 {100+dist*.24} {365-dist} 0 8'
    send(view)
    time.sleep(int(os.getenv("ASH_WARMUP","34")))
    send('gamemode creative @a','tp @a 0 90 365','setblock 1 90 365 crafting_table',
         'give @a minecraft:poisonous_potato[minecraft:custom_data={ashfall:"crystal"}] '+str(charge),
         'give @a nether_star','give @a obsidian 16','execute as @a at @s run ash craft warhead '+str(charge),
         'setblock 1 90 365 air','execute as @a at @s run ash arm confirm','gamemode spectator @a',view)
    time.sleep(5)
    (client/'record.now').touch()
    waitfor('SCALE start',60)
    trigger=time.monotonic()
    deadline=trigger+life/5+90
    while time.monotonic()<deadline:
        log=(report/'client.log').read_text(errors='replace')
        start=re.search(r'FX DISTANCE .*?tick=(\d+)',log)
        impact=re.search(r'FX SCALE .*?tick=(\d+)',log)
        if start and impact:
            last=int(impact[1])-int(start[1])+life
            if time.monotonic()>trigger+life/24 and any(int(f.stem[5:])>=last for f in (client/'screenshots').glob('take-*.png')):
                break
        if game.poll()!=None:raise RuntimeError('client stopped')
        time.sleep(1)
    else:raise RuntimeError('cloud capture incomplete')
    (client/'record.now').unlink()
    time.sleep(1)
    spans['blast']=[0,last]
    log=(report/'server.log').read_text(errors='replace')
    radius=int(re.search(r'SCALE start .*?radius=(\d+) .*?compact=false',log)[1])
    top=f'tp @a 0 {74+max(54,radius)*1.95} 365 0 90'
    send('time set 8500',top)
    if 'SCALE complete' not in log:
        send('tick sprint 120000')
        waitfor('SCALE complete',10800)
        send('tick sprint stop')
    send('forceload remove 0 365',top)
    time.sleep(24)
    take('overhead',5)
    send(f'tp @a {-.485*max(54,radius)} {74+1.32*max(54,radius)} {365-.931*max(54,radius)} -27.5 51.5')
    time.sleep(10)
    (lab/'orbit.now').touch()
    take('orbit',13)
    (client/'finish.now').touch()
    if game.wait(timeout=75):raise RuntimeError('client exit')
