"""Record a 64 kg stationary detonation in a disposable seeded world."""
import os,re,time,json

def capture(lab,client,report,server,game,waitfor):
    case=int(os.environ['ASH_BURIAL'])
    assert 1<=case<=6
    def send(cmd):
        print(cmd,file=server.stdin,flush=True)
    def log():return (report/'server.log').read_text(errors='replace')
    for cmd in ('gamerule minecraft:advance_time false','time set 7900','weather clear 10000',
                'gamemode spectator @a','tp @a 0 138 365 0 36','forceload add -32 333 32 397'):
        send(cmd)
    time.sleep(24)
    (lab/'burial.now').write_text(str(case))
    waitfor('BURIAL site',90)
    y,ground,x,z=map(int,re.search(r'BURIAL site (-?\d+) ground=(-?\d+) x=(-?\d+) z=(-?\d+)',log()).groups())
    send(f'forceload add {x-40} {z-40} {x+40} {z+40}')
    def view(which):
        if which=='tunnel':send(f'tp @a {x+.5} {y-1} {z-22.5} 0 0')
        if which=='inside':send(f'tp @a {x+.5} {y+1} {z-10.5} 0 18')
        if which=='land':send(f'tp @a {x+.5} {ground+33} {z-99.5} 0 14')
        if which=='vent':send(f'tp @a {x+6} {ground+52} {z-139.5} 0 8')
        if which=='wide':send(f'tp @a {x+.5} {ground+140} {z-422.5} 0 0')
        if which=='over':send(f'tp @a {x+.5} {ground+90} {z-17.5} 0 78')
    if case>3:
        send(f'tp @a {x+.5} {ground+135} {z-475.5} 0 -4')
    else:view(['','tunnel','vent','wide'][case])
    time.sleep(22 if case<3 else 42)
    (client/'capture.now').touch()
    takes={}
    def begin():
        old=set((client/'screenshots').glob('take-*.png'))
        (client/'record.now').touch()
        return old
    def end(name,old):
        (client/'record.now').unlink()
        time.sleep(.65)
        frames=sorted(set((client/'screenshots').glob('take-*.png'))-old)
        takes[name]=[int(f.stem[5:]) for f in [frames[0],frames[-1]]]
        (report/'takes.json').write_text(json.dumps(takes))
    (lab/'fire.now').touch()
    time.sleep(5)
    old=begin()
    waitfor('BURIAL outcome',80)
    assert f'BURIAL outcome {case} ' in log(),log()[-800:]
    time.sleep([0,13,23,38,33,33,20][case])
    end('blast',old)
    waitfor('BURIAL cleared',100)
    # Optional longer test. Keep the same observer until the live FX cloud has expired.
    if case==3 and os.getenv('ASH_WAIT_FOR_FADE')=='1':
        view('over')
        deadline=time.monotonic()+1400
        while time.monotonic()<deadline:
            old=begin()
            time.sleep(.6)
            end('probe',old)
            if takes['probe'][1]>7840:break
            if game.poll()!=None:raise RuntimeError('client stopped')
            time.sleep(12)
        else:raise RuntimeError('cloud did not expire')
        del takes['probe']
        (report/'fade.txt').write_text('complete')
    for name in (['land'] if case>3 else [[],['inside','land'],['over','inside'],['over','inside']][case]):
        if name=='inside':send('effect give @a minecraft:night_vision 40 0 true')
        else:send('effect clear @a')
        view(name)
        time.sleep(6 if name=='inside' else 10)
        old=begin()
        time.sleep(5)
        end(name,old)
    (client/'finish.now').touch()
    if game.wait(timeout=75):raise RuntimeError('client exit')
