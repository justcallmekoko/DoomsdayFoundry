import time

def capture(lab,client,report,server,game,waitfor):
    for command in ['gamerule minecraft:advance_time false','time set 7000','weather clear 10000',
                    'gamemode spectator @a','tp @a 0.5 68 12 180 25']:
        print(command,file=server.stdin,flush=True)
    time.sleep(6)
    for mark in ['capture.now','record.now']:(client/mark).touch()
    (lab/'ash_scene.now').touch()
    (lab/'start.now').touch()
    waitfor('DEPOSIT 550 ',60)
    for target in ['1024 75 1024','0.5 68 12 180 25']:
        print('tp @a '+target,file=server.stdin,flush=True)
        time.sleep(6)
    (client/'finish.now').touch()
    if game.wait(timeout=40):raise RuntimeError('ash recording failed')
    log=(report/'client.log').read_text(errors='replace')
    assert 'FX OVERCAST' in log and 'FX PASS' in log
