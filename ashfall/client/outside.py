"""Encode one fixed camera take at the native tick rate."""
from pathlib import Path
import re
import subprocess
import sys

from validate_capture import validate

report = Path(sys.argv[1])
scene = sys.argv[2]
assert scene in ('outside', 'telephoto')
validate(report, 20, 200, scene)
frames = {int(p.stem[5:]): p for p in (report / 'frames').glob('shot-*.png')}
target = report / (scene + '.mp4')
first = min(frames)
if scene == 'telephoto':
    # Keep a one-second lead-in after the nearby terrain has loaded.
    log = (report / 'client.log').read_text(errors='replace')
    impact = int(re.search(r'FX SCALE .*?tick=(\d+)', log)[1])
    start = int(re.search(r'FX DISTANCE .*?tick=(\d+)', log)[1])
    first = max((t for t in frames if t <= impact-start-20), default=first)
command = [
    'ffmpeg', '-v', 'error', '-xerror', '-y', '-f', 'image2pipe', '-framerate', '20',
    '-c:v', 'png', '-i', 'pipe:0', '-an', '-c:v', 'libx264', '-threads', '6', '-preset', 'veryfast',
    '-crf', '15', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', target
]
with subprocess.Popen(command, stdin=subprocess.PIPE) as encoder:
    # Hold the last frame if a slow render missed a tick.
    for tick in range(first, max(frames) + 1):
        if tick in frames:
            image = frames[tick].read_bytes()
        encoder.stdin.write(image)
    encoder.stdin.close()
    if encoder.wait():
        raise RuntimeError('Encoding failed')
print(target)
