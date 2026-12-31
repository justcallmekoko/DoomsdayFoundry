"""Compare two ridge captures at matching simulation ticks."""
import re
import subprocess
import sys
from bisect import bisect_left
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


class Capture:
    def __init__(self, directory):
        log = (directory / 'client.log').read_text(errors='replace')
        start = int(re.search(r'FX DISTANCE 8 tick=(\d+)', log)[1])
        offset = int(re.search(r'FX SCALE .*?tick=(\d+)', log)[1]) - start
        self.frames = {int(f.stem[5:]) - offset: f for f in (directory / 'frames').glob('shot-*.png')}
        self.ticks = sorted(self.frames)

    def frame(self, tick):
        i = bisect_left(self.ticks, tick)
        t = min(self.ticks[max(0, i-1):i+1], key=lambda x: abs(x-tick))
        if abs(t-tick) > 5:
            raise ValueError(f'Missing footage near tick {tick}')
        with Image.open(self.frames[t]) as frame:
            return frame.convert('RGB').resize((960, 540), Image.Resampling.BILINEAR)


def main(before, after, output, exposure=False, halo=False):
    captures = [Capture(before), Capture(after)]
    title = ImageFont.truetype('segoeuib.ttf', 27)
    mono = ImageFont.truetype('consolab.ttf', 22)
    bg = '#10151c'
    white = '#f4f6fa'
    mint = '#72e4ca'
    header = Image.new('RGB', (1920, 660), bg)
    draw = ImageDraw.Draw(header)
    labels = [('0.4.9', 'Fixed exposure'), ('0.4.10', 'Automatic exposure')] if exposure else [
        ('0.4.8', 'Estimated ground'), ('0.4.9', 'Distant Horizons depth')]
    if halo:
        labels = [('0.4.9', 'Original light'), ('0.4.11', 'Original light + darker surroundings')]
    for x, (version, label), color in zip((0, 960), labels, ('#ffc68a', mint)):
        draw.text((x+28, 30), version, color, mono, anchor='lm')
        draw.text((x+124, 29), label, white, title, anchor='lm')
    draw.text((28, 628), 'DoomsdayFoundry    /    8 local chunks    /    256 distant chunks',
              '#b9c6d4', mono, anchor='lm')
    with subprocess.Popen(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'rgb24',
                           '-s', '1920x660', '-r', '20', '-i', '-', '-an', '-c:v', 'libx264',
                           '-crf', '18', '-preset', 'veryfast', '-pix_fmt', 'yuv420p',
                           '-movflags', '+faststart', str(output)], stdin=subprocess.PIPE) as encoder:
        intro = Image.new('RGB', header.size, bg)
        ImageDraw.Draw(intro).text((960, 330), 'Warning   /   Intense flash ahead', white, title, anchor='mm')
        for _ in range(60):
            encoder.stdin.write(intro.tobytes())
        for tick in range(-40, 721):
            frame = header.copy()
            for i, capture in enumerate(captures):
                frame.paste(capture.frame(tick), (960*i, 60))
            draw = ImageDraw.Draw(frame)
            draw.line((960, 60, 960, 599), bg, width=2)
            phase = 'Behind the ridge' if tick < 120 else 'Approach' if tick < 345 else (
                'Detail transition' if tick < 440 else 'Above the ridge')
            draw.text((1892, 628), f'{phase}    /    {tick/20:+05.1f} s', mint, mono, anchor='rm')
            encoder.stdin.write(frame.tobytes())
    if encoder.returncode:
        raise SystemExit(encoder.returncode)


if __name__ == '__main__':
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('before', 'after', 'output'):
        parser.add_argument(name, type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--exposure', action='store_true')
    mode.add_argument('--halo', action='store_true')
    main(**vars(parser.parse_args()))
