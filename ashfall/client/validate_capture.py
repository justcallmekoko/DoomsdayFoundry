import math,re
from ctypes import c_float
def lifetime(charge):
    # Match Java float operations and Math.round (positive half ticks round up).
    scale=c_float(.8+8.2*charge/(120+charge)).value
    slow=c_float(1+.5*scale).value
    return math.floor(c_float(900*slow).value+.5)

def validate(report,full,charge,scene,close=False):
    life=lifetime(charge)
    log=(report/'client.log').read_text(errors='replace')
    assert 'FX disabled' not in log and 'Failed to compile' not in log
    assert log.count('Warhead armed')==(4 if scene=='low' else 1)
    assert f'FX DISTANCE {full} ' in log and f'life={life}' in log and 'FX PASS' in log, 'No successful custom render'
    assert len(list((report/'frames').glob('*.png'))) >= (life*.75 if scene=='movie' else 8)
    if scene=='wind':
        assert len(list((report/'frames').glob('*.png')))>=1800
        origin=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])
        first=int(re.search(r'FX FIRST ASH tick=(\d+)',log)[1])
        # 200 crystals, 3200 blocks east, 569-block radiation field.
        assert 1860<=first-origin<=1885, first-origin
        print('Downwind ash after',first-origin,'ticks')
        assert '3200.500000' in (report/'server.log').read_text(errors='replace'), 'Missing downwind observer'
        check_glow(report,log,origin)
    if close:
        first=int(re.search(r'FX FIRST ASH tick=(\d+)',log)[1])
        origin=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])
        expected=math.ceil(140*(1+.5*(.8+8.2*charge/(120+charge))))
        print('First ash after',first-origin,'ticks. Expected',expected)
        assert expected-3<=first-origin<=expected+8
    print('Captured',report,flush=True)

def check_glow(report,log,origin):
    from PIL import Image,ImageStat
    start=int(re.search(r'FX DISTANCE .*?tick=(\d+)',log)[1])
    frames={int(p.stem[5:]):p for p in (report/'frames').glob('shot-*.png')}
    # With the fixed camera, two dry patches just inside the scorch edge
    # should stay lit at least as brightly as the terrain farther out.
    for age in (160,240,320):
        t=origin-start+age
        k=min(frames,key=lambda i:abs(i-t))
        assert abs(k-t)<10, 'Missing glow frame'
        with Image.open(frames[k]) as frame:
            gray=frame.convert('L')
            def mean(box):
                return ImageStat.Stat(gray.crop(box)).mean[0]
            outer=mean((360,507,399,525))
            for box in [(450,502,496,519),(790,502,830,519)]:
                assert mean(box)>=outer*.9, ('Dark scorch patch',age,box)
