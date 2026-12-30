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
    if scene in ('outside','telephoto'):
        start=int(re.search(r'FX DISTANCE .*?tick=(\d+)',log)[1])
        impact=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])-start
        frames=sorted(int(p.stem[5:]) for p in (report/'frames').glob('shot-*.png'))
        assert frames[0]<impact and frames[-1]>impact+life+60
        assert 'FX FIRST ASH' not in log and 'FX OVERCAST' not in log
        server=(report/'server.log').read_text(errors='replace')
        views=re.findall('Teleported FXObserver to (.*)',server)
        assert views[-1].startswith('5890.500000, 130.000000, 371.500000')
        print(scene,len(frames),'frames, impact at',impact,'last frame',frames[-1])
    if scene in ('mobs','side'):
        mob_samples(report)
        assert len(list((report/'frames').glob('*.png')))>=575
    if scene in ('hurt','clear'):
        server=(report/'server.log').read_text(errors='replace')
        for i in range(5):
            samples=re.findall(rf'MOB {i} age=(\d+) hp=([\d.]+)',server)
            assert len(samples)==30, (i,len(samples))
            hp=[float(h) for _,h in samples]
            if scene=='hurt':
                first=next(int(t) for t,h in samples if float(h)<hp[0])
                assert 223<=first<=228 and min(hp)>0, (i,first,hp)
            else:
                assert min(hp)==max(hp)>0, (i,hp)
        if scene=='clear':
            assert 'PLUME inner=1 outer=0' in server
            assert '5890.500000' in server
    if scene=='forest':
        server=(report/'server.log').read_text(errors='replace')
        samples=[tuple(map(int,row)) for row in re.findall(r'FOREST age=(\d+) logs=(\d+) leaves=(\d+)',server)]
        assert samples and samples[0][0]==0
        first=next(t for t,l,b in samples if l<samples[0][1] or b<samples[0][2])
        assert 185<=first<=202, samples
        assert any(t<=213 and l<samples[0][1]*.65 and b<samples[0][2]*.35 for t,l,b in samples), samples
        origin=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])
        ash=int(re.search(r'FX FIRST ASH tick=(\d+)',log)[1])
        sky=int(re.search(r'FX OVERCAST tick=(\d+)',log)[1])
        assert 550<=ash-origin<=575 and 70<=sky-ash<=200
        assert len(list((report/'frames').glob('*.png')))>=1150
        from PIL import Image,ImageStat
        frames={int(p.stem[5:]):p for p in (report/'frames').glob('shot-*.png')}
        start=int(re.search(r'FX DISTANCE .*?tick=(\d+)',log)[1])
        # A nearby tree can obscure either side. Pick the brighter corner
        # before impact and keep that same patch for the comparison.
        with Image.open(frames[min(frames,key=lambda k:abs(k-20))]) as frame:
            corners=[(0,0,230,100),(1050,0,1280,100)]
            patch=max(corners,key=lambda box:ImageStat.Stat(frame.convert('L').crop(box)).mean[0])
        def sky_light(t):
            with Image.open(frames[min(frames,key=lambda k:abs(k-t))]) as frame:
                return ImageStat.Stat(frame.convert('L').crop(patch)).mean[0]
        assert sky_light(origin-start+1450)<.85*sky_light(20), 'Daylight did not dim'
        print('Forest',samples[0],samples[-1],'ash',ash-origin,'overcast',sky-origin)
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

def mob_samples(report):
    server=(report/'server.log').read_text(errors='replace')
    samples=[{} for _ in range(5)]
    for row in re.findall(r'MOB (\d+) age=(\d+) hp=([\d.]+) x=([-\d.]+) y=([-\d.]+) z=([-\d.]+) vx=([-\d.]+)',server):
        i,t=map(int,row[:2])
        samples[i][t]=tuple(map(float,row[2:]))
    for i,m in enumerate(samples):
        hp=m[192][0]
        tick=next(k for k in sorted(m) if m[k][0]<hp)
        health,x,y,z,speed=m[tick]
        expected=math.ceil(math.dist((x,y,z),(-190.5,106.5,371.5))/2)
        assert health==0, (i,tick,health)
        assert abs(tick-expected)<=1 and speed>1.7, (i,tick,expected,speed)
        assert max(v[1] for v in m.values())>m[192][1]+.5
        print('Mob',i,'tick',tick,'HP',hp,'to',health,'velocity',speed)
    return samples
