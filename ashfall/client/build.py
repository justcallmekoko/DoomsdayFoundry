"""Package the optional vanilla-renderer client module using the local Minecraft installation."""
import os, subprocess, json, zipfile, tempfile
from pathlib import Path
here=Path(__file__).resolve().parent
root=here.parents[1]
mc=Path(os.getenv("MINECRAFT_HOME",Path(os.environ.get("APPDATA","."))/".minecraft"))
ver=mc/"versions/26.4.1/26.4.1"
manifest=json.loads(Path(str(ver)+".json").read_text())
jars=[Path(str(ver)+".jar")]
for lib in manifest["libraries"]:
    path=mc/"libraries"/lib["downloads"]["artifact"]["path"]
    if path.exists():jars.append(path)
for d in ["net/fabricmc","org/ow2"]:
    jars+=list((root/".tools/field-lab/libraries"/d).rglob("*.jar"))
import sys
sys.path.insert(0,str(root))
from bootstrap import java_home, JAVA
jdk=java_home()/'bin'
out=root/"build/ashfall"
out.mkdir(exist_ok=True,parents=True)
if __name__=="__main__":
    with tempfile.TemporaryDirectory(dir=out) as tmp:
        subprocess.run([jdk/"javac","-proc:none","--release","25","-encoding","UTF-8","-cp",os.pathsep.join(map(str,jars)),"-d",tmp,*(here/"src").rglob("*.java")],check=True)
        with zipfile.ZipFile(out/"ashfallfx.jar","w",zipfile.ZIP_DEFLATED) as z:
            for folder in (Path(tmp),here/"resources"):
                for p in folder.rglob("*"):
                    if p.is_file():z.write(p,p.relative_to(folder))
        print(out/"ashfallfx.jar")
        if "--test" in sys.argv:
            cp=os.pathsep.join([tmp,*map(str,jars)])
            subprocess.run([jdk/"javac","-proc:none","-cp",cp,"-d",tmp,root/"tests/Exposure.java"],check=True)
            subprocess.run([jdk/"java","-ea","-cp",cp,"ashfallfx.Exposure"],check=True)
