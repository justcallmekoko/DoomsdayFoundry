"""Build the server mod. Run from the repository root."""
import os, sys, subprocess, shutil, zipfile, json, tempfile, datetime
from pathlib import Path
root=Path(__file__).resolve().parents[1]
os.chdir(root)
base=root/'.tools/field-lab'
import sys
sys.path.insert(0,str(root))
from bootstrap import java_home, JAVA
jdk=java_home()/'bin'
os.environ['TEST_JAVA']=str(jdk/JAVA)
out=root/'build/ashfall'
out.mkdir(exist_ok=True,parents=True)
from pack import build as build_pack
build_pack(out)
cp=[p for d in ('libraries','versions') for p in (base/d).rglob('*.jar')]+[base/'mods/carpet.jar']
with tempfile.TemporaryDirectory(dir=out) as tmp:
    for test in (False,True):
        if test and '--test' not in sys.argv: break
        src=list(Path('ashfall/tests' if test else 'ashfall/src').rglob('*.java'))
        subprocess.run([jdk/'javac','-proc:none','--release','25','-encoding','UTF-8','-cp',os.pathsep.join(map(str,[*cp,tmp])),'-d',tmp,*src],check=True)
        jar=out/('probe.jar' if test else 'ashfall.jar')
        with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
            for p in Path(tmp).rglob('*.class'): z.write(p,p.relative_to(tmp))
            for p in Path('ashfall/resources').rglob('*'):
                if not p.is_file():continue
                data=p.read_bytes()
                if test and p.name=='fabric.mod.json':
                    obj=json.loads(data)
                    obj['entrypoints']['main'].append('ashfall.Trials')
                    data=json.dumps(obj).encode()
                z.writestr(p.relative_to('ashfall/resources').as_posix(),data)
        print(jar,flush=True)
        if not test:
            with zipfile.ZipFile(jar) as z:
                assert not any("Trials" in f for f in z.namelist())
                assert json.loads(z.read("fabric.mod.json"))["entrypoints"]["main"]==["ashfall.Ashfall"]
if '--test' in sys.argv:
    assert 'eula=true' in (base/'eula.txt').read_text().splitlines()
    report=out/datetime.datetime.now().strftime('%Y%m%d-%H%M%S')
    report.mkdir()
    with tempfile.TemporaryDirectory(dir=root/'.tools',prefix='ashfall-') as tmp:
        lab=Path(tmp)
        for d in ('libraries','versions'): shutil.copytree(base/d,lab/d)
        if (base/'.fabric/server').is_dir(): shutil.copytree(base/'.fabric/server',lab/'.fabric/server')
        (lab/'mods').mkdir()
        for f in ('server.jar','launcher.jar','mods/carpet.jar','eula.txt'): shutil.copy(base/f,lab/f)
        shutil.copy(jar,lab/'mods')
        (lab/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nlevel-seed=24680\nonline-mode=true\nwhite-list=true\npause-when-empty-seconds=-1\nview-distance=4\nsimulation-distance=3\nspawn-protection=0\n')
        totals={}
        for phase in ('field','restart'):
            os.environ["ASH_PHASE"]=phase
            result=subprocess.run([sys.executable,'tests/server.py',lab,'@complete'])
            log=report/(phase+'.log')
            shutil.copy(lab/'run.log',log)
            data=log.read_text(encoding='utf8')
            rows=[l for l in data.splitlines() if 'ASH PASS' in l]
            totals[phase]=len(rows)
            print(log,len(rows),'passed',flush=True)
            if result.returncode or not rows or 'PROBE COMPLETE '+phase not in data or 'ERROR]' in data or 'ASH FAIL' in data:
                print(data[-2800:])
                sys.exit(1)
        field=(report/'field.log').read_text(encoding='utf8')
        inputs=json.loads(field.split('SURVIVAL_INPUTS ',1)[1].splitlines()[0])
        inputs['mod']=json.loads(Path('ashfall/resources/fabric.mod.json').read_text())['version']
        inputs['minecraft']=json.loads(Path('ashfall/resources/fabric.mod.json').read_text())['depends']['minecraft']
        # A final boot uses only the release build and an optional compatibility jar.
        (lab/'mods/probe.jar').unlink()
        shutil.copy(out/'ashfall.jar',lab/'mods')
        companion=Path(os.getenv('TEST_COMPANION',''))
        if companion.is_file():shutil.copy(companion,lab/'mods')
        subprocess.run([sys.executable,'tests/server.py',lab,'help ash','@2'],check=True)
        release=report/'release.log'
        shutil.copy(lab/'run.log',release)
        log=release.read_text(encoding='utf8')
        assert 'ERROR]' not in log and 'PROBE COMPLETE' not in log and '/ash' in log and 'Stopping server' in log, release
        summary={'passed':sum(totals.values()),'checks':totals,'release_boot':True,'with_companion':companion.is_file()}
        (report/'results.json').write_text(json.dumps(summary,indent=2))
        (out/'survival-inputs.json').write_text(json.dumps(inputs,indent=2,sort_keys=True)+'\n')
        print(summary)
