"""Prepare a disposable build lab."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tarfile
import tempfile
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parent
TOOLS = ROOT / ".tools"
LAB = TOOLS / "field-lab"
DEPS = json.loads((ROOT / "dependencies.json").read_text(encoding="utf8"))
JAVA = "java.exe" if os.name == "nt" else "java"


def digest(path):
    h = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def fetch(spec, target):
    if target.exists():
        if digest(target) != spec["sha256"]:
            raise SystemExit(f"Unexpected checksum for {target}. Move it aside and retry.")
        return
    print("Downloading", target.name, flush=True)
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
        part = Path(tmp) / "download"
        with urllib.request.urlopen(spec["url"], timeout=120) as source, part.open("wb") as out:
            shutil.copyfileobj(source, out)
        if digest(part) != spec["sha256"]:
            raise SystemExit(f"Checksum mismatch for {target.name}")
        part.replace(target)


def java_home():
    system = {"Darwin": "mac"}.get(platform.system(), platform.system().lower())
    arch = platform.machine().lower()
    arch = {"amd64": "x64", "x86_64": "x64", "arm64": "aarch64"}.get(arch, arch)
    spec = DEPS["jdk"].get(system + "-" + arch)
    dest = TOOLS / "temurin-25"
    home = dest / "Contents/Home" if system == "mac" else dest
    candidates = [home, *TOOLS.glob("jdk-25*")]
    if os.getenv("JAVA_HOME"):
        candidates.insert(0, Path(os.environ["JAVA_HOME"]))
    for candidate in candidates:
        release = candidate / "release"
        if (release.is_file() and 'JAVA_VERSION="25.' in release.read_text()
                and (candidate / "bin" / JAVA.replace("java", "javac")).is_file()):
            return candidate.resolve()
    if not spec or dest.exists():
        raise SystemExit("Set JAVA_HOME to a working JDK 25 installation.")
    archive = TOOLS / spec["url"].split("/")[-1]
    fetch(spec, archive)
    with tempfile.TemporaryDirectory(dir=TOOLS) as tmp:
        if archive.suffix == ".zip":
            with zipfile.ZipFile(archive) as z:
                z.extractall(tmp)
        else:
            if not hasattr(tarfile, "data_filter"):
                raise SystemExit("Update Python or set JAVA_HOME to JDK 25.")
            with tarfile.open(archive) as tar:
                tar.extractall(tmp, filter="data")
        [jdk] = Path(tmp).iterdir()
        jdk.rename(dest)
    return home


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--accept-eula", action="store_true", help="Accept https://aka.ms/MinecraftEULA for the test server")
    parser.add_argument("--test", action="store_true")
    parser.add_argument("--client", action="store_true")
    args = parser.parse_args()
    eula = LAB / "eula.txt"
    if not eula.exists() or "eula=true" not in eula.read_text().splitlines():
        if not args.accept_eula:
            parser.error("Review https://aka.ms/MinecraftEULA and pass --accept-eula if you agree.")
        LAB.mkdir(parents=True, exist_ok=True)
        eula.write_text("eula=true\n")
    home = java_home()
    env = dict(os.environ, JAVA_HOME=str(home), TEST_JAVA=str(home / "bin" / JAVA))
    for name, spec in DEPS["server"].items():
        fetch(spec, LAB / name)
    def run(*command):
        subprocess.run([sys.executable, *command], cwd=ROOT, env=env, check=True)
    if not all((LAB / d).is_dir() for d in ("versions", "libraries", ".fabric/server")):
        (LAB / "server.properties").write_text("server-ip=127.0.0.1\nserver-port=0\nwhite-list=true\n")
        run("tests/server.py", LAB)
    run("ashfall/build.py", *(["--test"] if args.test else []))
    if args.client:
        run("ashfall/client/build.py", *(["--test"] if args.test else []))


if __name__ == "__main__":
    main()
