"""Run three full-size blasts on a disposable loopback server, using the built release."""
import os, sys, shutil, tempfile, zipfile, subprocess, json, datetime
from pathlib import Path

root=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root))
from bootstrap import java_home, JAVA
jdk=java_home()/'bin'
base=root/'.tools/field-lab'
out=root/'build/ashfall'
ticks=int(os.getenv('STRESS_TICKS','2000'))
assert ticks>=1000 and 'eula=true' in (base/'eula.txt').read_text().splitlines()
report=out/datetime.datetime.now().strftime('stress-%Y%m%d-%H%M%S.log')
print(report,flush=True)
with tempfile.TemporaryDirectory(dir=root/'.tools',prefix='stress-') as tmp:
    lab=Path(tmp)
    for d in ('libraries','versions'): shutil.copytree(base/d,lab/d)
    if (base/'.fabric/server').is_dir(): shutil.copytree(base/'.fabric/server',lab/'.fabric/server')
    (lab/'mods').mkdir()
    for f in ('server.jar','launcher.jar','mods/carpet.jar','eula.txt'): shutil.copy(base/f,lab/f)
    if os.getenv('STRESS_DH'):
        for f in ('DistantHorizons-3.5.0-26.4.1.jar','ashfall-fabric-api.jar'): shutil.copy(root/'.tools'/f,lab/'mods')
    jar=out/'ashfall.jar'
    cp=[p for d in ('libraries','versions') for p in (lab/d).rglob('*.jar')]+[lab/'mods/carpet.jar',jar]
    subprocess.run([jdk/'javac','-proc:none','--release','25','-cp',os.pathsep.join(map(str,cp)),'-d',lab,root/'ashfall/tests/Stress.java'],check=True)
    with zipfile.ZipFile(jar) as src,zipfile.ZipFile(lab/'mods/stress.jar','w') as dst:
        for f in src.namelist():
            data=src.read(f)
            if f=='fabric.mod.json':
                obj=json.loads(data)
                print(obj['version'])
                obj['entrypoints']['main'].append('ashfall.Stress')
                data=json.dumps(obj).encode()
            dst.writestr(f,data)
        dst.write(lab/'ashfall/Stress.class','ashfall/Stress.class')
    (lab/'server.properties').write_text('''server-ip=127.0.0.1
server-port=0
level-seed=24680
online-mode=true
white-list=true
pause-when-empty-seconds=-1
view-distance=32
simulation-distance=5
spawn-protection=0
''')
    env=dict(os.environ,TEST_JAVA=str(jdk/JAVA),STRESS_TICKS=str(ticks))
    result=subprocess.run([sys.executable,root/'tests/server.py',lab,'@stress'],env=env)
    shutil.copy(lab/'run.log',report)
    log=report.read_text(encoding='utf8')
    for line in log.splitlines():
        if 'STRESS ' in line: print(line)
    if result.returncode or 'PROBE COMPLETE stress' not in log or 'ERROR]' in log or 'Stopping server' not in log:
        sys.exit('Stress run failed. See '+str(report))
