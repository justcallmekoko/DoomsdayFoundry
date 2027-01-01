"""Resolve a fresh client instance and optionally smoke-test it on a loopback server."""
import urllib.parse
import hashlib, json, shutil, socket, sys, tempfile, time, tomllib, urllib.request
from pathlib import Path
from zipfile import ZipFile
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'ashfall/client'))
from modpack import build, out, pack, root

def install(client):
    with ZipFile(build()) as z:
        index=json.loads(z.read('modrinth.index.json'))
        assert index['dependencies']=={'minecraft':'26.4.1','fabric-loader':'0.20.1'}
        assert index['game']=='minecraft' and index['formatVersion']==1
        names=['mods/ashfallfx.jar','resourcepacks/'+pack,'options.txt','config/DistantHorizons.toml']
        assert sorted(z.namelist())==sorted(['modrinth.index.json']+['overrides/'+n for n in names])
        for name in names:
            p=client/name
            p.parent.mkdir(parents=True,exist_ok=True)
            p.write_bytes(z.read('overrides/'+name))
    assert len(index['files'])==2
    for entry in index['files']:
        url,=entry['downloads']
        assert url.startswith('https://cdn.modrinth.com/data/')
        name=urllib.parse.unquote(url.split('/')[-1])
        assert Path(name).name==name and entry['path']=='mods/'+name
        jar=client/entry['path']
        with urllib.request.urlopen(url,timeout=60) as response:
            data=response.read()
        assert len(data)==entry['fileSize']
        for alg in ['sha1','sha512']:
            assert hashlib.new(alg,data).hexdigest()==entry['hashes'][alg]
        jar.write_bytes(data)
    mods={}
    for jar in (client/'mods').glob('*.jar'):
        with ZipFile(jar) as z:
            m=json.loads(z.read('fabric.mod.json'))
            mods[m['id']]=m['version']
    print(mods,flush=True)
    assert set(mods)=={'ashfallfx','fabric-api','distanthorizons'}
    assert mods['ashfallfx']==index['versionId']
    check(client)

def check(client):
    settings=tomllib.loads((client/'config/DistantHorizons.toml').read_text(encoding='utf-8'))
    assert settings['client']['advanced']['graphics']['quality']['lodChunkRenderDistanceRadius']==256
    options=dict(line.split(':',1) for line in (client/'options.txt').read_text().splitlines() if ':' in line)
    assert 'file/'+pack in json.loads(options['resourcePacks'])

def launch(lab,client):
    from build import jars,jdk,manifest,mc,os,subprocess
    base=root/'.tools/field-lab'
    assert 'eula=true' in (base/'eula.txt').read_text().splitlines()
    for d in ('libraries','versions'):
        shutil.copytree(base/d,lab/d)
    (lab/'mods').mkdir()
    for f in ('server.jar','launcher.jar','mods/carpet.jar','eula.txt'):
        shutil.copy(base/f,lab/f)
    shutil.copy(out/'ashfall.jar',lab/'mods')
    for jar in (client/'mods').glob('*.jar'):
        if jar.name!='ashfallfx.jar':shutil.copy(jar,lab/'mods')
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        port=sock.getsockname()[1]
    (lab/'server.properties').write_text(f'server-ip=127.0.0.1\nserver-port={port}\nonline-mode=false\nwhite-list=false\nview-distance=8\nsimulation-distance=3\n')
    # Only skip the interactive first-run screens in this disposable test.
    with (client/'options.txt').open('a') as options:
        options.write('onboardAccessibility:false\njoinedFirstServer:true\npauseOnLostFocus:false\n')
    cp=os.pathsep.join(str(p) for p in jars if 'natives-' not in p.name or 'natives-windows.jar' in p.name)
    with (lab/'pack-server.log').open('w') as log,(lab/'pack-client.log').open('w') as clog:
        server=subprocess.Popen([jdk/'java','-Xmx5G','-jar','launcher.jar','nogui'],cwd=lab,stdin=subprocess.PIPE,stdout=log,stderr=subprocess.STDOUT,text=True)
        game=None
        try:
            def waitfor(msg):
                for _ in range(120):
                    if msg in (lab/'pack-server.log').read_text(errors='replace'):return
                    if server.poll()!=None or (game and game.poll()!=None):break
                    time.sleep(1)
                raise RuntimeError((msg,server.poll(),game and game.poll()))
            waitfor('Done (')
            args=['--version','26.4.1','--gameDir',client,'--assetsDir',mc/'assets','--assetIndex',manifest['assetIndex']['id'],'--username','FXObserver','--accessToken','0','--width','960','--height','540','--quickPlayMultiplayer',f'127.0.0.1:{port}']
            game=subprocess.Popen([jdk/'java','-Xmx6G','-XX:StackShadowPages=32','-Dorg.lwjgl.system.allocator=system','-Dashfall.test=true','--enable-native-access=ALL-UNNAMED','--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED','-cp',cp,'net.fabricmc.loader.impl.launch.knot.KnotClient',*args],cwd=client,env=dict(os.environ,ALSOFT_DRIVERS='null'),stdout=clog,stderr=subprocess.STDOUT)
            waitfor('joined the game')
            time.sleep(20)
            check(client)
            text=(lab/'pack-client.log').read_text(errors='replace')
            assert any('Reloading ResourceManager:' in line and 'file/'+pack in line for line in text.splitlines())
            assert 'FX PASS' in text and 'FX disabled' not in text and game.poll() is None
            assert 'DH rendering definition bound to: [Blaze3D: OPEN_GL]' in text
            print('Connected with pack active and DH 256')
        finally:
            if server.poll() is None:
                print('stop',file=server.stdin,flush=True)
            if game and game.poll() is None:
                game.terminate()
                game.wait(timeout=30)
            server.wait(timeout=90)
            for file in [*lab.glob('pack-*.log'),*client.glob('hs_err_pid*.log')]:
                shutil.copy(file,out)

if __name__=='__main__':
    with tempfile.TemporaryDirectory(dir=out) as tmp:
        lab=Path(tmp)
        install(lab/'client')
        if '--launch' in sys.argv:launch(lab,lab/'client')
