"""Export the upper crafting panel from the 1280 x 720 recipe capture."""
from pathlib import Path
import re
import subprocess
import sys

report = Path(sys.argv[1])
out = report / 'panels'
out.mkdir(exist_ok=True)
frames = sorted((report / 'frames').glob('recipe-*.png'))
keys = re.findall(r'RECIPE (\w+) \{', (report / 'server.log').read_text(errors='replace'))
assert keys and sorted(keys) == [f.stem[7:] for f in frames]
for frame in frames:
    name = frame.name.replace('-crystal.', '-u235.')
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', frame, '-vf',
                    'crop=528:216:375:111', out / name], check=True)
print(len(frames), 'recipe panels in', out)
