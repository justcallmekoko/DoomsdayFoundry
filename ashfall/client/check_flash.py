"""Compare matching wide shots with and without local shadow tracing."""
import re
import sys
from pathlib import Path

import numpy as np
from PIL import Image


def take(path):
    log = (path / 'client.log').read_text(errors='replace')
    server = (path / 'server.log').read_text(errors='replace')
    assert '18000 tick' in server and '5890.500000, 130.000000, 371.500000' in server
    assert 'FX PASS' in log and 'FX SCALE 5.925' in log
    start = int(re.search(r'FX DISTANCE 20 tick=(\d+)', log)[1])
    hit = int(re.search(r'FX SCALE .*?tick=(\d+)', log)[1])
    return {int(p.stem[5:])+start-hit:p for p in (path / 'frames').glob('shot-*.png')}


def ground(path):
    with Image.open(path) as image:
        assert image.size == (1280,720)
        rgb = np.asarray(image.crop((0,480,1280,720)), dtype=np.float32)
    return rgb[:,:,:3] @ np.array([.2126,.7152,.0722], dtype=np.float32)


a,b = [take(Path(arg)) for arg in sys.argv[1:]]
shared = sorted(a.keys() & b.keys())
before = max(t for t in shared if t <= -10)
assert np.median(abs(ground(a[before])-ground(b[before]))) < 3
hits = [t for t in shared if 2 <= t <= 18]
assert hits
t = hits[0]
lit,control = ground(a[t]),ground(b[t])
baseline = ground(a[before])
mask = abs(baseline-ground(b[before])) < 2
delta = (control-lit)[mask]
print('Luma before, flash, no shadows:',baseline.mean(),lit.mean(),control.mean())
print('Fraction dimmed by at least 15 levels:',np.mean(delta>15))
assert 57 < lit.mean() < 115
assert lit.mean() > 2*baseline.mean()
assert mask.mean() > .75 and np.mean(delta>15) > .01
assert np.mean(abs(delta)<5) > .1
