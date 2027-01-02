"""Run an isolated server until the probe finishes, then request a clean stop."""
import pathlib
import subprocess
import sys
import threading
import time

root = pathlib.Path(sys.argv[1])
import os
java = os.environ["TEST_JAVA"]
jar = "launcher.jar"
stress = sys.argv[2:] == ['@stress']
ticks = int(os.environ['STRESS_TICKS']) if stress else 0
limit = max(360, ticks // 4 + 120)
flags = ['-Xmx12G', f'-Dstress.ticks={ticks}'] if stress else ['-Xmx3G']
done = threading.Event()
sent = threading.Event()
failed = threading.Event()
process = subprocess.Popen(
    [str(java), *flags, '-jar', jar, 'nogui'], cwd=root,
    stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    text=True, errors='replace'
)

def drive():
    for command in sys.argv[2:]:
        if command in ('@complete','@stress'):
            if not done.wait(limit-60 if stress else 90):
                failed.set()
                break
        elif command.startswith('@'):
            time.sleep(float(command[1:]))
        else:
            print(command, file=process.stdin, flush=True)
    sent.set()
    print('stop', file=process.stdin, flush=True)

def timeout():
    if process.poll() is None:
        failed.set()
        process.kill()

watchdog = threading.Timer(limit, timeout)
watchdog.daemon = True
watchdog.start()
started = False
try:
    with (root/'run.log').open('w', encoding='utf8') as log:
        for line in process.stdout:
            print(line, end='', file=log, flush=True)
            if not started and 'Done (' in line:
                started = True
                threading.Thread(target=drive, daemon=True).start()
            if 'PROBE COMPLETE' in line or 'Encountered an unexpected exception' in line:
                done.set()
    code = process.wait()
finally:
    watchdog.cancel()
sys.exit(code or int(failed.is_set() or not sent.is_set()))
