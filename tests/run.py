"""Run the server and visual suites with fresh test settings."""
from pathlib import Path
import os
import subprocess
import sys

root = Path(__file__).resolve().parents[1]
env = {key: value for key, value in os.environ.items() if not key.startswith("ASH_")}


def run(*args, **settings):
    subprocess.run([sys.executable, *args], cwd=root, env={**env, **settings}, check=True)


run("bootstrap.py", "--test", "--client")
reports = root / "build/ashfall"
run("ashfall/client/playtest.py", ASH_SCENE="single", ASH_FULL="20", ASH_U235_KG="64", ASH_COMPACT="false")
before = set(reports.glob("visual-*"))
run("ashfall/client/playtest.py", ASH_SCENE="ash", ASH_FULL="8")
[ash] = set(reports.glob("visual-*")) - before
run("ashfall/client/ash_film.py", ash)
before = set(reports.glob("visual-*"))
run("ashfall/client/playtest.py", ASH_SCENE="ash_meter", ASH_FULL="12", ASH_COMPACT="false")
[dust] = set(reports.glob("visual-*")) - before
run("ashfall/client/ash_meter_film.py", dust)
for pack in ("0", "1"):
    run("ashfall/client/playtest.py", ASH_SCENE="book", ASH_FULL="6", ASH_PACK=pack)
    run("ashfall/client/playtest.py", ASH_SCENE="spin", ASH_FULL="6", ASH_PACK=pack)
    run("ashfall/client/playtest.py", ASH_SCENE="panel", ASH_FULL="6", ASH_PACK=pack)
run("ashfall/client/playtest.py", ASH_SCENE="panel_mirv", ASH_FULL="6")
galleries = []
for scene, pack in (("gallery","1"), ("gallery","0"), ("catalog","1")):
    before = set(reports.glob("visual-*"))
    run("ashfall/client/playtest.py", ASH_SCENE=scene, ASH_FULL="8", ASH_PACK=pack)
    [report] = set(reports.glob("visual-*")) - before
    galleries.append(report)
run("ashfall/client/check_gallery.py", *galleries)
before = set(reports.glob("visual-*"))
run("ashfall/client/playtest.py", ASH_SCENE="sickness", ASH_FULL="10")
[clinic] = set(reports.glob("visual-*")) - before
run("ashfall/client/recovery.py", clinic)
before = set(reports.glob("visual-*"))
run("ashfall/client/playtest.py", ASH_SCENE="meter", ASH_FULL="10")
[meter] = set(reports.glob("visual-*")) - before
run("ashfall/client/recovery.py", meter)
for scene in ("single", "low"):
    run("ashfall/client/playtest.py", ASH_SCENE=scene, ASH_FULL="20")
run("ashfall/client/playtest.py", ASH_SCENE="ridge", ASH_FULL="8",
    ASH_DH="1", ASH_LOD="256", ASH_U235_KG="200", ASH_WARMUP="40")
run("ashfall/client/playtest.py", ASH_SCENE="backlog", ASH_FULL="20", ASH_U235_KG="200")
before = set(reports.glob("visual-*"))
run("ashfall/client/playtest.py", ASH_SCENE="survey", ASH_FULL="20",
    ASH_DH="1", ASH_LOD="256", ASH_U235_KG="200")
[report] = set(reports.glob("visual-*")) - before
run("ashfall/client/measure.py", report)
run("ashfall/client/edit.py", report)
before.add(report)
run("ashfall/client/playtest.py", ASH_SCENE="wind", ASH_FULL="20",
    ASH_DH="1", ASH_LOD="256", ASH_U235_KG="200")
[wind] = set(reports.glob("visual-*")) - before
run("ashfall/client/edit.py", wind, "--wind")
before.add(wind)
run("ashfall/client/playtest.py", ASH_SCENE="forest", ASH_FULL="20",
    ASH_DH="1", ASH_LOD="256", ASH_U235_KG="200")
[forest] = set(reports.glob("visual-*")) - before
run("ashfall/client/edit.py", forest, "--forest")

captures = []
for scene in ("mobs", "side"):
    before = set(reports.glob("visual-*"))
    run("ashfall/client/playtest.py", ASH_SCENE=scene, ASH_FULL="20",
        ASH_DH="1", ASH_LOD="256", ASH_U235_KG="200", ASH_WARMUP="17")
    [capture] = set(reports.glob("visual-*")) - before
    captures.append(capture)
run("ashfall/client/mob_film.py", *captures)
