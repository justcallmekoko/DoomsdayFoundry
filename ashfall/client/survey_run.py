import time,shutil,json
def film(lab,client,report,server,game,waitfor,charge,life):
    spans={}
    def send(*commands):
        for command in commands:print(command,file=server.stdin,flush=True)
    def record(name,seconds):
        print('take',name,flush=True)
        flag=client/'record.now'
        flag.touch()
        time.sleep(seconds)
        flag.unlink()
        time.sleep(.7)
        frames=sorted((client/'screenshots').glob('take-*.png'))
        assert frames
        spans[name]=[next(reversed(spans.values()))[1]+1 if spans else 0,int(frames[-1].stem[5:])]
        (report/'takes.json').write_text(json.dumps(spans))
    def survey(tag):
        (lab/(tag+'.now')).touch()
        waitfor('SURVEY '+tag+' missing',35)
        shutil.copy(lab/(tag+'.csv'),report)
        assert 'SURVEY '+tag+' missing 0' in (report/'server.log').read_text(errors='replace')
    top='tp @a 0 530 365 0 90'
    view='tp @a 0 205 -410 0 -5'
    send('gamerule minecraft:advance_time false','time set 9000','weather clear 10000','gamemode spectator @a',top)
    (client/'capture.now').touch()
    time.sleep(38)
    survey('before')
    record('before',5)
    send('forceload add 0 365','time set 11800',view)
    time.sleep(31)
    send('gamemode creative @a','tp @a 0 90 365','setblock 1 90 365 crafting_table',
         'give @a minecraft:poisonous_potato[minecraft:custom_data={ashfall:"crystal"}] '+str(charge),
         'give @a nether_star','give @a obsidian 16','execute as @a at @s run ash craft warhead '+str(charge),
         'setblock 1 90 365 air','execute as @a at @s run ash arm confirm','gamemode spectator @a',view,'forceload remove 0 365')
    time.sleep(4)
    record('blast',life/20+12)
    send('time set 9000',top)
    time.sleep(12)
    if 'SURVEY sweep finished' not in (report/'server.log').read_text(errors='replace'):
        send('tick sprint 10000')
    waitfor('SURVEY sweep finished',650)
    send('tick sprint stop','time set 9000')
    time.sleep(14)
    survey('after')
    record('after',6)
    send('tp @a -329 375 104 -51.57 36.43')
    time.sleep(12)
    (lab/'fly.now').touch()
    record('flight',22)
    send('tp @a 0 112 250 0 21')
    time.sleep(9)
    record('ground',6)
    (client/'finish.now').touch()
    if game.wait(timeout=75):raise RuntimeError('client exited abnormally')
