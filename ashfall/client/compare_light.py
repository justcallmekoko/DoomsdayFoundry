"""Build a synchronized lighting comparison and a separate uninterrupted long view."""
import bisect,json,re,subprocess,sys
from pathlib import Path
from PIL import Image,ImageStat

def series(d,tag,end):
    log=(d/'client.log').read_text(errors='replace')
    impact=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])-int(re.search(r'FX DISTANCE .*?tick=(\d+)',log)[1])
    frames={int(p.stem.split('-')[1])-impact:p for p in sorted((d/'frames').glob('*.png'))}
    keys=sorted(frames)
    # Align the two cameras at first rendered light. The first shader compilation can skip ticks.
    first=next(k for k in keys if k>0)
    if tag!='distant':
        frames={k-(first-1 if k>0 else 0):v for k,v in frames.items()}
        keys=sorted(frames)
    assert keys[0]<=-50 and keys[-1]>=end-1
    def at(i):return frames[keys[bisect.bisect_right(keys,i)-1]]
    stats={}
    for i in [-20,6,20,60,140,240,380,500,780]:
        with Image.open(at(i)) as pic:
            gray=pic.convert('L')
            stats[i/20]=[round(ImageStat.Stat(x).mean[0],1) for x in (gray,gray.crop((540,345,740,455)))]
    print(tag,stats,flush=True)
    (d/'luminance.json').write_text(json.dumps(stats,indent=2))
    output=d/(tag+'.ffconcat')
    with output.open('w') as fp:
        for i in range(-50,end):
            fp.write(f"file 'frames/{at(i).name}'\noption framerate 20\nduration 0.05\n")
    return ['-f','concat','-safe','0','-i',output]

def encode(args,output):
    subprocess.run(['ffmpeg','-loglevel','error','-xerror','-y',*args,'-an','-r','20','-c:v','libx264','-preset','veryfast','-crf','15','-pix_fmt','yuv420p','-movflags','+faststart',output],check=True)

if __name__=='__main__':
    dirs=[Path(a).resolve() for a in sys.argv[1:]]
    if len(dirs)==1:
        d=dirs[0]
        series(d,'distant',int(re.search(r'FX SCALE .*?life=(\d+)',(d/'client.log').read_text(errors='replace'))[1])+22)
        # Feed PNG bytes through one decoder for the long single-camera shot.
        output=d.parent/'DoomsdayFoundry-Full.mp4'
        with subprocess.Popen(['ffmpeg','-loglevel','error','-xerror','-y','-f','image2pipe','-framerate','20','-c:v','png','-i','pipe:0','-an','-c:v','libx264','-preset','veryfast','-crf','15','-pix_fmt','yuv420p','-movflags','+faststart',output],stdin=subprocess.PIPE) as proc:
            for line in (d/'distant.ffconcat').read_text().splitlines():
                if line.startswith("file '"):proc.stdin.write((d/line[6:-1]).read_bytes())
            proc.stdin.close()
            if proc.wait():raise RuntimeError('encoding failed')
    else:
        old,new=dirs
        font="fontcolor=white:fontsize=23"
        graph=("[0:v]scale=960:540[left];[1:v]scale=960:540[right];"
               "[left][right]hstack,pad=1920:600:0:60:color=0x13171C,"
               f"drawtext={font}:x=24:y=16:text='Before     /     775 blocks',"
               f"drawtext={font}:x=984:y=16:text='After     /     775 blocks'")
        encode([*series(old,'previous',850),*series(new,'current',850),'-filter_complex',graph],new.parent/'DoomsdayFoundry-Comparison.mp4')
