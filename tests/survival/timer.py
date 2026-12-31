"""Compile a separate opt-in timing jar. --check runs a local nonhuman clock control."""
import json, os, shutil, subprocess, sys, tempfile, zipfile
from pathlib import Path
here=Path(__file__).resolve().parent
root=here.parents[1]
sys.path.insert(0,str(root))
from bootstrap import java_home,JAVA
jdk=java_home()/'bin'
lab=root/'.tools/field-lab'
out=root/'build/ashfall'
target=out/'solo-timing.jar'
src=root/'ashfall/src'
with tempfile.TemporaryDirectory(dir=root/'.tools') as tmp:
    work=Path(tmp)
    main=src/'ashfall/Ashfall.java'
    code=main.read_text(encoding='utf8')
    tick='public void onTick(MinecraftServer server){'
    run='static int run(ServerPlayer p,String line){'
    assert code.count(tick)==code.count(run)==1
    code=code.replace(tick,tick+'Timing.tick(server);').replace(run,run+"""
        int result=measured(p,line);
        if(result==1)Timing.accepted(p,line);
        return result;
    }
    static int measured(ServerPlayer p,String line){""")
    (work/main.name).write_text(code,encoding='utf8')
    classes=work/'classes'
    jars=[p for folder in ['libraries','versions'] for p in (lab/folder).rglob('*.jar')]+[lab/'mods/carpet.jar']
    subprocess.run([jdk/'javac','-proc:none','--release','25','-encoding','UTF-8','-cp',os.pathsep.join(map(str,jars)),
                    '-d',classes,work/main.name,here/'Timing.java',*[p for p in src.rglob('*.java') if p!=main]],check=True)
    with zipfile.ZipFile(target,'w',zipfile.ZIP_DEFLATED) as jar:
        for folder in [classes,root/'ashfall/resources']:
            for p in folder.rglob('*'):
                if p.is_file():jar.write(p,p.relative_to(folder).as_posix())
    print(target)
    if '--check' in sys.argv:
        assert 'eula=true' in (lab/'eula.txt').read_text().splitlines()
        for d in ('libraries','versions','.fabric/server'):
            if (lab/d).exists():shutil.copytree(lab/d,work/d)
        (work/'mods').mkdir()
        for f in ('server.jar','launcher.jar','mods/carpet.jar','eula.txt'):shutil.copy(lab/f,work/f)
        shutil.copy(target,work/'mods')
        (work/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\nwhite-list=true\ngamemode=survival\ndifficulty=normal\nview-distance=6\nsimulation-distance=6\nlevel-seed=492601\n')
        env=dict(os.environ,TEST_JAVA=str(jdk/JAVA),JAVA_TOOL_OPTIONS='-Ddf.profile=experienced -Ddf.route=missile')
        with (out/'clock.log').open('w') as log:
            subprocess.run([sys.executable,root/'tests/server.py',work,'player ClockTest spawn in survival','@12','player ClockTest move forward','@65','gamemode creative ClockTest','@1'],env=env,stdout=log,check=True)
        row=json.loads((work/'solo.json').read_text())
        # End the control by switching modes. This must disqualify the session.
        assert row['status']=='invalid_session' and row['ticks']>=1000 and not row['milestones']
        assert 'ClockTest' not in json.dumps(row) and row['difficulty']=='NORMAL'
        print(row)
        (out/'clock.json').write_text(json.dumps(row,sort_keys=True))
