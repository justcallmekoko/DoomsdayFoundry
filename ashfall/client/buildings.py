"""Record the same three buildings in a disposable flat world."""
import time,json
def capture(lab,client,report,server,game,waitfor):
    def send(*cmds):
        for cmd in cmds:print(cmd,file=server.stdin,flush=True)
    def audio():return (report/'game.wav').stat().st_size/384000
    (lab/'structures.now').touch()
    send('gamerule minecraft:advance_time false','time set 9000','weather clear 10000','gamemode spectator @a','tp @a 0.5 81 21.5 180 34')
    time.sleep(7)
    (client/'capture.now').touch()
    ranges=[]
    flag=client/'record.now'
    def files():return sorted((client/'screenshots').glob('take-*.png'))
    for i,view in enumerate(['0.5 81 21.5 180 34','0.5 65 19.5 180 -3','9 76 19 157 25','0.5 80 24 180 24']):
        send('tp @a '+view)
        (lab/f'reset{i}').touch()
        waitfor('BUILT '+str(i),20)
        time.sleep(3)
        old=len(files())
        offset=audio()
        flag.touch()
        time.sleep(2.8)
        (lab/f'wave{i+1}').touch()
        waitfor(f'WALLS {i+1} 0 ',15)
        time.sleep(13.5 if i<3 else 17)
        flag.unlink()
        time.sleep(1)
        shots=files()[old:]
        ranges.append([int(p.stem[5:]) for p in [shots[0],shots[-1]]]+[offset])
        print(ranges[-1],flush=True)
        (report/'takes.json').write_text(json.dumps(ranges))
    (client/'finish.now').touch()
    if game.wait(timeout=40):raise RuntimeError('capture failed')
