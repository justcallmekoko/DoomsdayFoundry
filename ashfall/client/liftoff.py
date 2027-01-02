import time

def capture(lab,client,report,server,game,waitfor):
    def send(cmd):
        print(cmd,file=server.stdin,flush=True)
    for cmd in ['time set 11000','weather clear 10000','gamemode spectator @a',
                'fill -4 65 -4 4 65 4 minecraft:polished_deepslate',
                'tp @a 0.5 67 15 180 -21']:
        send(cmd)
    time.sleep(5)
    for mark in ['capture.now','record.now']:(client/mark).touch()
    (lab/'liftoff.now').touch()
    waitfor('COAST',30)
    (client/'finish.now').touch()
    if game.wait(timeout=40):raise RuntimeError('launch capture failed')
    assert 'FX PASS' in (report/'client.log').read_text(errors='replace')
