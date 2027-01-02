"""Automated visual smoke test. Hidden game window, disposable loopback server and local test player."""
from build import *
import sys, time, shutil, socket
base=root/'.tools/field-lab'
assert 'eula=true' in (base/'eula.txt').read_text().splitlines()
charge=int(os.getenv("ASH_U235_KG",os.getenv("ASH_CRYSTALS","3")))
from validate_capture import lifetime,validate
life=lifetime(charge)
scene=os.getenv("ASH_SCENE","single")
backlog=scene=="backlog"
if backlog:assert charge==200 and os.getenv('ASH_FULL','20')=='20'
flags={"movie":["-Dfx.movie=true"],"low":["-Dashfall.low=true","-Dashfall.reduced=true"]}.get(scene,[])
offset={'hurt':54,'clear':112}.get(scene,0)
mobs=scene in ('mobs','side') or offset>0
dust=scene=="ash_meter"
meter=scene=="meter" or dust
sickness=scene=='sickness' or meter
if sickness:flags+=['-Dfx.movie=true','-Dfx.survey=true','-Dfx.sickness=true']
workshop=scene=='workshop'
if workshop:flags+=['-Dfx.movie=true','-Dfx.survey=true']
creative=scene=="creative"
if creative:flags.append("-Dfx.creative=true")
preview=scene=='preview'
book=scene=='book' or preview
if preview:flags.append('-Dfx.preview=true')
spin=scene=='spin'
panel=scene in ('panel','panel_mirv')
recipes=scene=='recipes' or book or spin or panel
drag=panel and os.getenv('ASH_DRAG')=='1'
if drag:flags.append('-Dfx.drag=true')
if panel:flags.append('-Dfx.panel=true')
if spin:flags.append('-Dfx.spin=true')
if book:flags.append('-Dfx.book=true')
if recipes:flags.append('-Dfx.recipes=true')
catalog=scene=='catalog' or workshop or recipes
gallery=scene=='gallery' or catalog
burial=scene=="burial"
packed=scene=='liftoff' or creative or (recipes and os.getenv("ASH_PACK","1")=="1") or burial or sickness or workshop or (gallery and os.getenv('ASH_PACK')=='1')
telephoto=scene=='telephoto'
control=scene=='shadow_control'
outside=scene=='outside' or telephoto or control
night=outside and os.getenv('ASH_NIGHT')=='1'
if control:
    assert night, 'Use ASH_NIGHT=1 for the midnight shadow control'
forest=scene=='forest' or mobs or outside
ridge=scene=='ridge'
if ridge:
    assert charge==200 and os.getenv('ASH_DH') and os.getenv('ASH_LOD')=='256' and os.getenv('ASH_FULL')=='8'
    flags+=['-Dfx.movie=true']
if backlog:flags+=['-Dfx.movie=true']
if forest:
    assert charge==200
    flags+=['-Dfx.movie=true']
wind=scene=='wind'
if wind:
    assert charge==200
    flags+=['-Dfx.movie=true']
    os.environ['ASH_WIDE']='1'
structures=scene in ('structures','ash','liftoff')
survey=burial or scene in ('survey','scale') or structures
if survey: flags+=['-Dfx.movie=true','-Dfx.survey=true']
flags.append(f'-Dfx.length={880 if ridge else life+1050 if backlog else 230 if control else life+245 if outside else 980 if offset else 840 if mobs else 1600 if forest else 3000 if wind else life+100}')
report=out/time.strftime(('ridge-' if ridge else 'backlog-' if backlog else 'visual-')+'%Y%m%d-%H%M%S')
report.mkdir()
print(report,flush=True)
with tempfile.TemporaryDirectory(dir=root/'.tools',prefix='fx-') as tmp:
    lab=Path(tmp)
    if outside and os.getenv('ASH_CENSUS')=='1':(lab/'census.now').touch()
    client=lab/'client'
    revisit=scene=='scale' and os.getenv('ASH_REVISIT')
    if revisit:
        saved=Path(revisit)
        shutil.copytree(saved/'world',lab/'world')
        cache='Distant_Horizons_server_data'
        if (saved/'client'/cache).exists():shutil.copytree(saved/'client'/cache,client/cache)
    (client/'mods').mkdir(parents=True)
    (lab/'mods').mkdir()
    for d in ('libraries','versions'):shutil.copytree(base/d,lab/d)
    if (base/'.fabric/server').is_dir():shutil.copytree(base/'.fabric/server',lab/'.fabric/server')
    for f in ('server.jar','launcher.jar','mods/carpet.jar','eula.txt'):shutil.copy(base/f,lab/f)
    shutil.copy(out/'ashfall.jar',lab/'mods')
    if sickness or survey or forest or gallery or backlog or ridge:
        probe=lab/'survey'
        libs=[*jars,out/'ashfall.jar',base/'mods/carpet.jar']
        subprocess.run([jdk/'javac','-proc:none','--release','25','-cp',os.pathsep.join(map(str,libs)),'-d',probe,here/'survey/Survey.java'],check=True)
        if backlog:
            # Simulate a stalled terrain worker in the disposable server only.
            path=lab/'Scour.java'
            original=(here.parent/'src/ashfall/Scour.java').read_text()
            marker='while(chunk<order().size()&&changes<EDIT_LIMIT){'
            assert original.count(marker)==1
            path.write_text(original.replace(marker,marker+
                f'if(chunk>=360&&w.getGameTime()-born<{life+135})return false;'))
            subprocess.run([jdk/'javac','-proc:none','--release','25','-cp',os.pathsep.join(map(str,libs)),'-d',probe,path],check=True)
        with zipfile.ZipFile(out/'ashfall.jar') as source,zipfile.ZipFile(lab/'mods/ashfall.jar','w') as z:
            for f in source.namelist():
                data=(probe/f).read_bytes() if backlog and f=='ashfall/Scour.class' else source.read(f)
                if f=='fabric.mod.json':
                    obj=json.loads(data)
                    obj['entrypoints']['main'].append('ashfall.Survey')
                    data=json.dumps(obj).encode()
                z.writestr(f,data)
            z.write(probe/'ashfall/Survey.class','ashfall/Survey.class')
    full=int(os.getenv('ASH_FULL','20' if backlog else '32'))
    horizon=int(os.getenv('ASH_LOD','128'))
    assert 2<=full<=32 and 32<=horizon<=512
    if os.getenv("ASH_DH"):
        for folder in (client,lab):
            for mod in ('DistantHorizons-3.5.0-26.4.1.jar','ashfall-fabric-api.jar'):
                shutil.copy(root/'.tools'/mod,folder/'mods')
            (folder/'config').mkdir(exist_ok=True)
            (folder/'config/DistantHorizons.toml').write_text(f'[client.advanced.graphics.genericRendering]\nenableCloudRendering = false\n[client.advanced.graphics.quality]\nlodChunkRenderDistanceRadius = {horizon}\n[server]\nmaxGenerationRequestDistance = {horizon}\nrealTimeUpdateDistanceRadiusInChunks = {horizon}\nmaxSyncOnLoadRequestDistance = {horizon}\n')
    if revisit:
        with (client/'config/DistantHorizons.toml').open('a') as f:
            f.write('[client.advanced.graphics.fog]\nenableDhFog = false\nenableVanillaFog = false\n')
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        port=sock.getsockname()[1]
    (lab/'server.properties').write_text(f'server-ip=127.0.0.1\nserver-port={port}\nlevel-seed=24680\nonline-mode=false\nwhite-list=false\nview-distance={full}\nsimulation-distance=3\nspawn-protection={16 if drag else 0}\ngamemode=creative\ndifficulty=peaceful\n')
    (client/'options.txt').write_text(f'tutorialStep:none\nonboardAccessibility:false\njoinedFirstServer:true\npauseOnLostFocus:false\nrenderClouds:false\nrenderDistance:{full}\nmaxFps:60\nenableVsync:false\nsoundCategory_master:0.0\n')
    if recipes or creative:
        with (client/'options.txt').open('a') as f:f.write('guiScale:3\nchatVisibility:2\n')
    if structures:
        layers=[dict(block='minecraft:'+b,height=h) for b,h in [('bedrock',1),('stone',112),('dirt',15),('grass_block',1)]]
        with (lab/'server.properties').open('a') as f:
            f.write('level-type=minecraft:flat\ngenerator-settings='+json.dumps(dict(layers=layers,biome='minecraft:plains',structure_overrides=[]))+'\n')
    if packed:
        from pack_server import offer
        if catalog or sickness or burial or creative:
            with (lab/'server.properties').open('a') as f:f.write('require-resource-pack=true\n')
        host=offer(lab,client,port,out/'DoomsdayFoundry-resources.zip')
    if telephoto:
        # Minimum vanilla field of view, 30 degrees.
        with (client/'options.txt').open('a') as f:f.write('fov:-1.0\n')
    audio_env=dict(ALSOFT_DRIVERS='null')
    if sickness or structures or burial:
        with (client/'options.txt').open('a') as f:
            f.write('guiScale:3\nsoundCategory_master:0.85\nsoundCategory_music:0.0\nchatVisibility:2\n')
        config=client/'audio.ini'
        config.write_text('[general]\nfrequency=48000\nchannels=stereo\n[wave]\nfile='+str((report/'game.wav').as_posix())+'\n')
        audio_env=dict(ALSOFT_DRIVERS='wave',ALSOFT_CONF=str(config))
    cp=os.pathsep.join(str(p) for p in jars if 'natives-' not in p.name or 'natives-windows.jar' in p.name)
    classes=lab/'classes'
    subprocess.run([jdk/'javac','-proc:none','--release','25','-cp',cp+os.pathsep+str(out/'ashfallfx.jar'),'-d',classes,*(here/'tests').glob('*.java')],check=True)
    with zipfile.ZipFile(out/'ashfallfx.jar') as source,zipfile.ZipFile(client/'mods/test.jar','w') as z:
        for f in source.namelist():
            if gallery and not (preview or drag) and f not in ('fabric.mod.json','ashfallfx.mixins.json'):continue
            data=source.read(f)
            if ridge and f.endswith('/thermal.fsh'):
                # Encode the centre ray distance and source in one corner pixel of the test jar.
                end=b'fragColor=vec4(outColor,1.);'
                assert data.count(end)==1
                data=data.replace(end,end+b"""
    if(gl_FragCoord.x<1. && gl_FragCoord.y<1.){
        vec2 mid=vec2(.5);
        float d=surfaceDistance(mid);
        float source=textureLod(DepthSampler,mid,0.).r>.000001?1.:0.;
        fragColor=vec4(clamp(d/255.,0.,1.),source,0.8,1.);
    }""")
            if control and f.endswith('/thermal.fsh'):
                # Identical flash, but remove occlusion in this temporary jar.
                call=b'float sunPass=flashShadow(pos+normal*.19,dir);'
                assert data.count(call)==1
                data=data.replace(call,b'float sunPass=1.;')
            if recipes and not (preview or drag) and f=='fabric.mod.json':
                data=json.dumps(dict(schemaVersion=1,id='gridcapture',name='Grid capture',version='1.0.0',
                    environment='client',mixins=['ashfallfx.mixins.json'])).encode()
            if f=='ashfallfx.mixins.json':
                cfg=json.loads(data)
                if gallery:cfg['client']=(cfg['client'] if preview or drag else [])+['Capture','Hidden']
                else:cfg['client']+=['Capture','Hidden','AshTiming']
                data=json.dumps(cfg).encode()
            z.writestr(f,data)
        for p in classes.rglob('*.class'):
            if not recipes or p.stem in ('Capture','Hidden'):z.write(p,p.relative_to(classes))
    with (report/'server.log').open('w') as log,(report/'client.log').open('w') as clog:
        server=subprocess.Popen([jdk/'java','-Xmx14G' if scene=='scale' and charge>=64 else '-Xmx8G','-Dashfall.compact='+os.getenv('ASH_COMPACT','false' if scene in ('single','ash','low') else 'true'),'-jar','launcher.jar','nogui'],cwd=lab,stdin=subprocess.PIPE,stdout=log,stderr=subprocess.STDOUT,text=True)
        game=None
        try:
            def waitfor(msg,timeout):
                for _ in range(timeout*10):
                    if msg in (report/'server.log').read_text(errors='replace'):return
                    if 'Disconnecting FXObserver' in (report/'server.log').read_text(errors='replace'):break
                    if server.poll()!=None or (game and game.poll()!=None):break
                    time.sleep(.1)
                raise RuntimeError(msg)
            waitfor('Done (',60)
            args=['--version','26.4.1','--gameDir',client,'--assetsDir',mc/'assets','--assetIndex',manifest['assetIndex']['id'],'--username','FXObserver','--accessToken','0','--graphicsBackend',os.getenv('ASH_BACKEND','opengl'),'--width','1280','--height','720','--quickPlayMultiplayer',f'127.0.0.1:{port}']
            game=subprocess.Popen([jdk/'java',*flags,'-Xmx7G','-Dashfall.test=true','-XX:StackShadowPages=32','--enable-native-access=ALL-UNNAMED','--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED','-Dorg.lwjgl.util.Debug=false','-Dorg.lwjgl.system.allocator=system',f'-XX:ErrorFile={report}/hs_err_pid%p.log','-cp',cp,'net.fabricmc.loader.impl.launch.knot.KnotClient',*args],cwd=client,env=dict(os.environ,**audio_env),stdout=clog,stderr=subprocess.STDOUT)
            waitfor('joined the game',75)
            time.sleep(.7)
            if sickness:
                for cmd in ['time set 10700','weather clear','tp @a 0 120 0']:
                    print(cmd,file=server.stdin,flush=True)
                time.sleep(3)
                # Grow a treeline beyond the clinic windows.
                for cmd in ['fill -20 114 10 20 114 31 grass_block',
                            'place feature minecraft:spruce -4 115 12','place feature minecraft:pine 5 115 14',
                            'place feature minecraft:mega_spruce -8 115 22','place feature minecraft:mega_pine 8 115 25',
                            'place feature minecraft:spruce 2 115 20','place feature minecraft:pine -2 115 17']:
                    print(cmd,file=server.stdin,flush=True)
                if dust:(lab/"dust.now").touch()
                if meter:(lab/'meter.now').touch()
                (lab/'sickness.now').touch()
                waitfor('CLINIC ready',20)
                time.sleep(4)
                (report/'audio-start.txt').write_text(str((report/'game.wav').stat().st_size))
                for signal in ['record.now','capture.now']:(client/signal).touch()
                (lab/'start.now').touch()
                waitfor('CLINIC end',155)
                (client/'finish.now').touch()
                if game.wait(timeout=30):raise RuntimeError('sickness recording failed')
            elif workshop:
                for cmd in ['time set 1800','weather clear','tp @a 0 125 0']:
                    print(cmd,file=server.stdin,flush=True)
                time.sleep(3)
                (lab/'workshop.now').touch()
                waitfor('WORKSHOP READY',25)
                time.sleep(3)
                for signal in ['record.now','capture.now']:(client/signal).touch()
                time.sleep(1)
                (lab/'start.now').touch()
                waitfor('FILM END',260)
                (client/'finish.now').touch()
                if game.wait(timeout=30):raise RuntimeError('workshop capture failed')
            elif creative:
                time.sleep(5)
                (client/'search.now').touch()
                assert game.wait(timeout=40)==0
            elif panel:
                time.sleep(4)
                if scene=='panel_mirv':(lab/'mirv.now').touch()
                (lab/'panel.now').touch()
                waitfor('PANEL DONE',52)
                time.sleep(.5)
                (client/'finish.now').touch()
                assert game.wait(timeout=25)==0
            elif spin:
                time.sleep(4)
                (lab/'spin.now').touch()
                waitfor('SPIN DONE',115)
                time.sleep(.5)
                (client/'finish.now').touch()
                assert game.wait(timeout=25)==0
            elif preview:
                time.sleep(4)
                (lab/'preview.now').touch()
                (lab/'recipe-0').touch()
                for key in ('guidance','frame','engine','icbm'):
                    (client/'book.now').write_text(key)
                    for _ in range(150):
                        if (client/f'screenshots/preview-{key}.png').exists():break
                        if game.poll()!=None:raise RuntimeError('Preview capture exited')
                        time.sleep(.1)
                    else:raise RuntimeError('Missing preview '+key)
                (client/'finish.now').touch()
                assert game.wait(timeout=35)==0
            elif recipes:
                import re
                keys=re.findall(r'recipe\("(\w+)"',(here.parent/'src/ashfall/Workshop.java').read_text(encoding='utf-8'))
                keys.remove("crystal")
                assert len(keys)==len(set(keys)) and keys
                time.sleep(4)
                for i,key in enumerate(keys):
                    if book:(client/'book.now').write_text(key)
                    (lab/f'recipe-{i}').touch()
                    for _ in range(200):
                        if (client/f'screenshots/recipe-{key}.png').exists():break
                        if game.poll()!=None:raise RuntimeError('Recipe capture exited')
                        time.sleep(.1)
                    else:raise RuntimeError('Missing recipe '+key)
                    waitfor('RECIPE '+key+' {',10)
                time.sleep(.5)
                (client/'finish.now').touch()
                assert game.wait(timeout=25)==0
            elif catalog:
                from catalog import shoot
                shoot(server,game,lab,client,report,waitfor)
            elif gallery:
                def send(command):
                    print(command,file=server.stdin,flush=True)
                for command in ['time set noon','weather clear','gamemode spectator @a','tp @a 0.5 198 0.5 0 0']:
                    send(command)
                time.sleep(3)
                send('fill -12 191 -3 12 207 10 air')
                send('fill -12 191 7 12 207 8 gray_concrete')
                send('fill -12 194 -3 12 197 7 deepslate_tiles')
                for x,label,tag in [(2.8,'Raw uranium','raw'),(-1.8,'Uranium-235 (1 kg)','refined')]:
                    send(f'summon item_display {x} 200 4.5 {{Tags:["{tag}"],billboard:"center",item_display:"gui",transformation:{{scale:[2.6f,2.6f,2.6f],translation:[0f,0f,0f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}}}')
                    send(f'summon text_display {x} 198.4 4.5 {{text:{{text:"{label}",color:"white"}},billboard:"center",background:0,line_width:255}}')
                time.sleep(1)
                (lab/'gallery.now').touch()
                waitfor('GALLERY ready',10)
                time.sleep(2)
                (client/'capture.now').touch()
                for _ in range(200):
                    if (client/'screenshots/frame-90.png').exists():break
                    time.sleep(.1)
                send('item replace entity @e[tag=raw] contents with minecraft:deepslate_emerald_ore')
                send('item replace entity @e[tag=refined] contents with minecraft:emerald')
                waitfor_frame=client/'screenshots/frame-142.png'
                for _ in range(250):
                    if waitfor_frame.exists():break
                    time.sleep(.1)
                import re
                x,y,z=map(int,re.search(r'CAVE (-?\d+) (-?\d+) (-?\d+)',(report/'server.log').read_text(errors='replace')).groups())
                send(f'tp @a {x-.5} {y-1} {z-2.25} 0 2')
                if game.wait(timeout=60):raise RuntimeError('gallery failed')
            elif structures:
                if scene=='liftoff':
                    from liftoff import capture
                elif scene=='ash':
                    from ash_test import capture
                else:
                    from buildings import capture
                capture(lab,client,report,server,game,waitfor)
            elif burial:
                from buried_run import capture
                capture(lab,client,report,server,game,waitfor)
            elif scene=='scale':
                from scale_run import film
                film(lab,client,report,server,game,waitfor,charge,life)
            elif survey:
                from survey_run import film
                film(lab,client,report,server,game,waitfor,charge,life)
            else:
                view='tp @a 0 175 -835 0 -4' if os.getenv('ASH_REMOTE') else 'tp @a 0 127 0 0 -15'
                if os.getenv('ASH_WIDE'):view='tp @a 0 205 -410 0 -5'
                if os.getenv('ASH_CLOSE'):view='tp @a 0 94 5 0 -13'
                if ridge:
                    view='tp @a 0 108 0 0 -3'
                    for cmd in ['gamemode spectator @a',view,'forceload add -80 192 80 260']:
                        print(cmd,file=server.stdin,flush=True)
                    time.sleep(6)
                    (lab/'ridge.now').touch()
                    waitfor('RIDGE ready',45)
                    print('tp @a 0 180 230',file=server.stdin,flush=True)
                    time.sleep(8)
                    print('forceload remove -80 192 80 260',file=server.stdin,flush=True)
                if backlog:view='tp @a -257 250 365 0 90'
                if forest:view='tp @a 211 70 371 90 -7'
                if outside:view='tp @a 5890 130 371 90 9'
                if telephoto:view='tp @a 5890 130 371 90 2'
                if mobs:view='tp @a 211 70 371 90 -3'
                if offset:view=f'tp @a {211+offset} 78 371 90 -3'
                if scene=='side':view='tp @a 207 71 361 8 8'
                for cmd in ['gamerule minecraft:advance_time false','time set 18000' if night else 'time set 12500','weather clear','gamemode spectator @a',view]:
                    print(cmd,file=server.stdin,flush=True)
                area='-44 365 76 365' if scene=='low' else '0 365'
                if forest:area='-191 371'
                print('forceload add '+area,file=server.stdin,flush=True)
                time.sleep(int(os.getenv('ASH_WARMUP','32')))
                match_forest=os.getenv('ASH_CLOSE') or os.getenv('ASH_WIDE')
                commands=['time set 11800' if match_forest else 'time set 12600','gamemode creative @a']
                if backlog or ridge:commands[0]='time set 6000'
                if forest:commands[0]='time set 18000' if night else 'time set 6000'
                height=106 if forest else 90 if match_forest else 94
                z=371 if forest else 365
                for x in ([-44,0,44,75] if scene=='low' else [-191] if forest else [0]):
                    commands.extend([f'tp @a {x} {height} {z}',f'setblock {x+1} {height} {z} crafting_table',
                        'give @a minecraft:poisonous_potato[minecraft:custom_data={ashfall:"crystal"}] '+str(charge),
                        'give @a nether_star','give @a obsidian 16',
                        'execute as @a at @s run ash craft warhead '+str(charge),
                        f'setblock {x+1} {height} {z} air','execute as @a at @s run ash arm confirm'])
                for command in commands+['gamemode spectator @a',view]:
                    print(command,file=server.stdin,flush=True)
                print('forceload remove '+area,file=server.stdin,flush=True)
                if mobs:
                    if scene=='side':(lab/'side.now').touch()
                    (lab/'mobs.now').write_text(str(offset))
                    waitfor('MOBS ready',10)
                time.sleep(5 if mobs else 7)
                (client/'capture.now').touch()
                if wind or offset:
                    # Wait on captured ticks so slow terrain generation cannot
                    # move the observer away before ash reaches the forest.
                    def wait_frame(tick):
                        until=time.monotonic()+180
                        while game.poll() is None and time.monotonic()<until:
                            if any(int(p.stem[5:])>=tick for p in (client/'screenshots').glob('shot-*.png')):
                                return
                            time.sleep(.5)
                        raise RuntimeError(f'Missing wind frame {tick}')
                    if offset:
                        wait_frame(475)
                        print('tp @a 5890 130 371 90 16' if scene=='clear' else 'tp @a 180 235 371 0 89',file=server.stdin,flush=True)
                    else:
                        wait_frame(580)
                        print('tp @a 3200 130 365 -90 7',file=server.stdin,flush=True)
                        wait_frame(2420)
                        print('time set 9000',file=server.stdin,flush=True)
                        print('tp @a 0 138 -137 0 32',file=server.stdin,flush=True)
                if game.wait(timeout=life/20+(240 if outside else 85)):raise RuntimeError('client exited abnormally')
        finally:
            if game and game.poll()==None:game.kill();game.wait()
            if server.poll()==None:
                print('stop',file=server.stdin,flush=True)
                server.wait(timeout=180 if scene=="scale" else 40)
            if scene=='scale' and os.getenv('ASH_KEEP_WORLD')=='1' and not revisit and server.returncode==0:
                saved=report/'saved'
                shutil.copytree(lab/'world',saved/'world',ignore=shutil.ignore_patterns('session.lock'))
                cache='Distant_Horizons_server_data'
                if (client/cache).exists():shutil.copytree(client/cache,saved/'client'/cache)
            if game: print('Exit',game.returncode,flush=True)
            for p in [*client.glob("hs_err*log"),*client.glob("crash-reports/*.txt")]:shutil.copy(p,report)
            if os.getenv('ASH_DH'):
                import sqlite3
                for cache in client.glob('Distant_Horizons_server_data/**/DistantHorizons.sqlite'):
                    with sqlite3.connect(cache.resolve().as_uri()+'?mode=ro',uri=True) as db:
                        stats=db.execute('select DetailLevel,count(*),min(PosX),max(PosX),min(PosZ),max(PosZ) from FullData group by DetailLevel').fetchall()
                    db.close()
                    (report/'terrain-cache.txt').write_text(repr(stats))
            for side in (client,lab):
                for config in (side/'config').glob('*orizons*.toml'):
                    shutil.copy(config,report/('client.toml' if side==client else 'server.toml'))
            if (client/'screenshots').exists():shutil.copytree(client/'screenshots',report/'frames')
            if (client/'logs/latest.log').exists():shutil.copy(client/'logs/latest.log',report/'latest.log')
    if burial:
        host.shutdown()
        host.server_close()
        assert host.downloaded
        sys.exit(0)
    if creative:
        host.shutdown()
        host.server_close()
        assert host.downloaded and (report/'frames/creative.png').exists()
        assert 'CREATIVE SEARCH OK' in (report/'client.log').read_text(errors='replace')
        sys.exit(0)
    if structures or scene=='scale':sys.exit(0)
    if sickness:
        host.shutdown()
        host.server_close()
        assert host.downloaded and (report/'frames/take-00000000.png').exists()
        if meter:
            if dust:assert "DUST 880" in (report/"server.log").read_text(errors="replace")
            assert 'CLINIC end meter' in (report/'server.log').read_text(errors='replace')
            print('Meter comparison',report)
            sys.exit(0)
        assert 'CLINIC end dose=0.0 max=20.0 bottles=3' in (report/'server.log').read_text(errors='replace')
        print('Recovery verified',report)
        sys.exit(0)
    if gallery:
        if packed:
            host.shutdown()
            host.server_close()
            assert host.downloaded
        if preview:
            assert all((report/'frames'/f'preview-{key}.png').exists() for key in ('guidance','frame','engine','icbm'))
            sys.exit(0)
        if panel:
            assert all((report/'frames'/f'panel-{stage}.png').exists() for stage in ('ring','built','loader','loaded','mounted','zoom','pan','map','invalid','targets','review'))
            print('Launch pad',report)
            sys.exit(0)
        if spin:
            assert all((report/'frames'/f'spin-{stage}.png').exists() for stage in ('idle','busy','ready'))
            print('Centrifuge',report)
            sys.exit(0)
        if recipes:
            assert len(list((report/'frames').glob('recipe-*.png')))==len(keys)
            print('Recipes',report)
            sys.exit(0)
        assert (report/'frames'/('take-00000000.png' if workshop else 'frame-90.png')).exists()
        print('Gallery',report)
        sys.exit(0)
    if night:
        server_log=(report/'server.log').read_text(errors='replace')
        assert 'Set minecraft:overworld to 18000 tick' in server_log
        assert 'advance_time is now set to false' in server_log
    validate(report,full,charge,scene,os.getenv('ASH_CLOSE'))
