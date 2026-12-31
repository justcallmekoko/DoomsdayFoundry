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
    distance=os.getenv('ASH_VIEW')
    replay=os.getenv('ASH_CLOSE_REPLAY')=='1' or distance is not None
    if distance is not None:
        assert int(distance) in (500,1200,2200,3600) and not os.getenv('ASH_REVISIT')
    if replay:assert charge==64
    if os.getenv('ASH_REVISIT'):
        send('gamerule minecraft:advance_time false','time set 8300','weather clear 10000','gamemode spectator @a',
             'tp @a 0 3600 365 0 90')
        waitfor('SCALE complete',300)
        time.sleep(50)
        take('overhead',8)
        for name,view in [('inner','0 2020 365 0 90'),('slant','0 1150 -1410 0 33'),('detail','0 525 -130 0 40')]:
            send('tp @a '+view)
            time.sleep(14)
            take(name,7)
        send('tp @a -986 2759 -1529 -27.5 51.5')
        time.sleep(18)
        (lab/'orbit.now').touch()
        take('orbit',13)
        (client/'finish.now').touch()
        if game.wait(timeout=75):raise RuntimeError('client exit')
        return
    dist=int(distance or 1200) if replay else 365 if charge<=10 else 750 if charge<=24 else 2200
    (report/'distance.txt').write_text(str(dist))
    send('gamerule minecraft:advance_time false','time set 18000' if os.getenv('ASH_NIGHT')=='1' else 'time set 10000','weather clear 10000','gamemode spectator @a',
         'forceload add 0 365','tp @a 0 220 365 0 90')
    city=charge>=64
    time.sleep(50 if city else 12)
    if city:
        send('tp @a 0 380 -735 0 10')
        time.sleep(32)
    if dist>2500:
        send('tp @a 0 628 -1835 0 8')
        time.sleep(32)
    view=f'tp @a 0 {100+dist*.24} {365-dist} 0 8'
    send(view)
    time.sleep(int(os.getenv("ASH_WARMUP","100" if city else "34")))
    if city:
        take('before',4)
    cue=lab/'remote.tmp'
    cue.write_text(str(charge))
    cue.rename(lab/'remote.now')
    time.sleep(5)
    (client/'record.now').touch()
    waitfor('SCALE start',60)
    trigger=time.monotonic()
    deadline=trigger+life/5+90
    last=None
    while time.monotonic()<deadline:
        if last is None:
            log=(report/'client.log').read_text(errors='replace')
            start=re.search(r'FX DISTANCE .*?tick=(\d+)',log)
            impact=re.search(r'FX SCALE .*?tick=(\d+)',log)
            if start and impact:
                # Both take IDs and the impact tick use the same client clock.
                last=int(impact[1])-int(start[1])+life
        if last is not None and time.monotonic()>trigger+life/24:
            if any(int(f.stem[5:])>=last for f in (client/'screenshots').glob('take-*.png')):
                break
        if game.poll()!=None:raise RuntimeError('client stopped')
        time.sleep(1)
    else:raise RuntimeError('cloud capture incomplete')
    (client/'record.now').unlink()
    time.sleep(1)
    spans['blast']=[spans.get('before',[-1,-1])[1]+1,last]
    if replay:
        (report/'takes.json').write_text(json.dumps(spans))
        (client/'finish.now').touch()
        if game.wait(timeout=75):raise RuntimeError('client exit')
        return
    log=(report/'server.log').read_text(errors='replace')
    radius=int(re.search(r'SCALE start .*?radius=(\d+) .*?compact=false',log)[1])
    # At 256 chunks the default DH fog can obscure a 4,000-block overhead.
    height=min(2250,74+max(54,radius)*1.95)
    top=f'tp @a 0 {height} 365 0 90'
    send('time set 8500',top)
    if 'SCALE complete' not in log:
        send('tick sprint 120000')
        # Tail the progress log while the sweep runs. Never advance on a timer.
        with (report/'server.log').open(errors='replace') as progress:
            end=time.monotonic()+10800
            tail=''
            while True:
                tail=tail[-32:]+progress.read()
                if 'SCALE complete' in tail:break
                if time.monotonic()>end or server.poll()!=None or game.poll()!=None:
                    raise RuntimeError('unfinished terrain sweep')
                time.sleep(1)
        send('tick sprint stop')
    send('forceload remove 0 365',top)
    time.sleep(60 if city else 24)
    take('overhead',7 if city else 5)
    if city:
        send('tp @a 0 1360 365 0 90')
        time.sleep(8)
        take('inner',6)
    send(f'tp @a {-.485*max(54,radius)} {74+1.32*max(54,radius)} {365-.931*max(54,radius)} -27.5 51.5')
    time.sleep(30 if city else 10)
    (lab/'orbit.now').touch()
    take('orbit',13)
    if city:
        send('tp @a 0 485 -120 0 40')
        time.sleep(20)
        take('detail',8)
    (client/'finish.now').touch()
    if game.wait(timeout=75):raise RuntimeError('client exit')
