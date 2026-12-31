import math,re
from ctypes import c_float
def lifetime(charge):
    # Match Java float operations and Math.round (positive half ticks round up).
    scale=c_float(.8+8.2*charge/(120+charge)).value
    slow=c_float(1+.5*scale).value
    return math.floor(c_float(2700*slow).value+.5)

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
    if scene=='ridge':check_ridge(report,log)
    if scene=='backlog':check_backlog(report,log,life)
    if scene=='wind':
        assert len(list((report/'frames').glob('*.png')))>=1800
        origin=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])
        first=int(re.search(r'FX FIRST ASH tick=(\d+)',log)[1])
        # 200 kg U-235, 3200 blocks east, 569-block radiation field.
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


def check_backlog(report,log,life):
    """Use fixed overhead camera coordinates to measure the front and delayed mesh."""
    from PIL import Image,ImageStat
    server=(report/'server.log').read_text(errors='replace')
    ticks=int(re.search(r'FX DISTANCE .*?tick=(\d+)',log)[1])
    impact=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])-ticks
    frames={int(p.stem[5:])-impact:p for p in (report/'frames').glob('shot-*.png')}
    def mean(age,box):
        k=min(frames,key=lambda t:abs(t-age))
        assert abs(k-age)<=5, ('capture gap',age,k)
        with Image.open(frames[k]) as frame:
            return ImageStat.Stat(frame.convert('RGB').crop(box)).mean
    # The bright ridge should cross the view centre 257 blocks from impact.
    arrivals={age:mean(age,(630,348,650,372))[2] for age in frames if 118<=age<=142}
    wave=max(arrivals,key=arrivals.get)
    assert abs(wave-257/2)<=4 and max(arrivals.values())-min(arrivals.values())>8,arrivals
    samples=[tuple(map(int,p)) for p in re.findall(r'SURVEY progress (\d+)/\d+ age=(\d+) radius=(\d+)',server)]
    packets=[(int(t),float(r)) for t,r in re.findall(r'FX TERRAIN age=(\d+) done=([\d.]+)',log)]
    assert packets and all(a[1]<=b[1] for a,b in zip(packets,packets[1:]))
    # Survey samples just after the tick. The cue precedes that tick's edits.
    stalled=[(t,r) for chunk,t,r in samples if chunk==360 and 400<t<life+135]
    assert len(stalled)>25 and stalled[-1][0]>=life
    for age,radius in stalled:
        t,bound=min(packets,key=lambda a:abs(age-a[0]))
        assert abs(t-age)<15 and bound==radius and radius<257, (age,t,bound,radius)
    assert packets[-1][1]>257 and packets[-1][0]>=life+135
    tile=(595,320,685,400)
    grass=mean(-25,tile)
    held=[mean(t,tile) for t in (life-60,life+25,life+85)]
    assert grass[1]>grass[0] and all(rgb[1]<grass[1]*.8 and rgb[0]>=rgb[1] for rgb in held), (grass,held)
    crossing=next(t for t,r in packets if r>=257)
    handoff=[mean(t,tile) for t in sorted(frames) if crossing-10<=t<=crossing+100]
    assert len(handoff)>80 and all(g-r<10 for r,g,b in handoff), "Grass returned during handoff"
    assert handoff[-1][2]>held[-1][2]+5, "The temporary layer never cleared"
    print('Checked',len(handoff),'handoff frames from tick',crossing-10)
    print('Wave at',wave,'ticks. Stalled radius',stalled[-1][1],'through tick',stalled[-1][0],
          'grass RGB',grass,'held RGB',held,'last progress',packets[-1])


def check_ridge(report,log):
    """Compare the shader's centre ray with the known stone slope during flight."""
    import ast,statistics
    from PIL import Image,ImageStat
    assert 'FX HORIZON range=' in log and 'Distant depth unavailable' not in log
    assert re.search(r'lodChunkRenderDistanceRadius\s*=\s*256\b',(report/'client.toml').read_text())
    assert ast.literal_eval((report/'terrain-cache.txt').read_text())[0][1]>0
    start=int(re.search(r'FX DISTANCE 8 tick=(\d+)',log)[1])
    offset=int(re.search(r'FX SCALE .*?tick=(\d+)',log)[1])-start
    frames={int(f.stem[5:])-offset:f for f in (report/'frames').glob('shot-*.png')}
    rays=[]
    for age in range(30,490,5):
        k=min(frames,key=lambda t:abs(t-age))
        if abs(k-age)>2:continue
        with Image.open(frames[k]) as frame:
            dist,source,marker=frame.getpixel((0,719))[:3]
        assert marker==204 and source in (0,255), (k,dist,source,marker)
        # The ridge rises two blocks for every block south. Solve the ray
        # intersection with y=2*z-300. Allow for staircase edges and LOD cells.
        a=max(0,(k-120)/560)
        u=a*a*(3-2*a)
        pitch=math.radians(-3+36*u)
        expected=(109.62+97*u+300-2*(.5+172*u))/(2*math.cos(pitch)+math.sin(pitch))
        rays.append((k,dist,source,expected))
    assert len(rays)>=75 and len({source for _,_,source,_ in rays})==2, 'Missing DH or local hits'
    errors=[abs(d-expected) for _,d,_,expected in rays]
    assert max(errors)<9 and statistics.median(errors)<3, (max(errors),statistics.median(errors))
    swaps=[(a,b) for a,b in zip(rays,rays[1:]) if a[2]!=b[2]]
    assert swaps and all(abs(a[1]-b[1])<10 for a,b in swaps), swaps
    def brightness(age):
        k=min(frames,key=lambda t:abs(t-age))
        a=max(0,min(1,(k-120)/560))
        u=a*a*(3-2*a)
        # Project the source through the moving camera's 70 degree vertical FOV.
        angle=math.atan2(109.62+97*u-94,365-172*u)-math.radians(-3+36*u)
        y=round(360+360*math.tan(angle)/math.tan(math.radians(35)))
        with Image.open(frames[k]) as f:
            return ImageStat.Stat(f.convert("L").crop((620,y-16,660,y+16))).mean[0]
    assert max(brightness(t) for t in (115,200,300,400))<155, 'Blast shining through ridge'
    for a,b in swaps:
        assert abs(brightness(a[0])-brightness(b[0]))<35, 'Lighting jump at detail transition'
    # Compare the shadow below the ridge with exposed ground on both sides.
    with Image.open(frames[min(frames,key=lambda t:abs(t-300))]) as f:
        def ground(x):
            return ImageStat.Stat(f.crop((x-30,490,x+30,530)).convert('L')).mean[0]
        assert ground(640)+40<min(ground(150),ground(1100)), 'Missing ridge shadow'
    assert brightness(600)>brightness(200)+60, 'Source still hidden after crest'
    # The ridge stays in place for six seconds. Track the same sky and
    # stone during the initial flash and the subsequent aperture change.
    def exposure_sample(age):
        k=min(frames,key=lambda t:abs(t-age))
        assert abs(k-age)<=4, ('Missing exposure sample',age,k)
        with Image.open(frames[k]) as f:
            gray=f.convert("L")
            sky=ImageStat.Stat(gray.crop((8,8,140,85))).mean[0]
            rock=ImageStat.Stat(gray.crop((590,340,690,415))).mean[0]
            ground=ImageStat.Stat(gray.crop((600,587,680,667))).mean[0]
            return sky,rock,gray.crop((400,80,880,330)).getextrema()[1],ground
    day=exposure_sample(-20)
    # Tick zero can still be the frame before the packet. If tick one was
    # dropped, compare the first captured post-impact frame within 200 ms.
    first=min(k for k in frames if k>0)
    assert first<=4, ('Missing opening frames',first)
    flash=exposure_sample(first)
    closed=exposure_sample(50)
    recovered=exposure_sample(450)
    assert flash[0]>day[0]+35, ('Missing opening flash',flash)
    assert closed[1]<day[1]*.55 and closed[3]<day[3]*.55, ('Missing silhouettes',closed)
    assert closed[2]>240 and recovered[0]>day[0]*.9 and recovered[3]>closed[3]*1.8, ('Lost highlights or recovery',closed,recovered)
    # A single white pixel misses loss of brightness across the halo.
    # Sample an open patch beside the ridge while the foreground is dark.
    for age in (50,90,125):
        k=min(frames,key=lambda t:abs(t-age))
        assert abs(k-age)<=4
        with Image.open(frames[k]) as f:
            glow=ImageStat.Stat(f.crop((830,325,870,365)).convert('L')).mean[0]
        assert glow>243, ('Dim halo',k,glow)
    print('Exposure (sky, rock, peak, ground)',day,flash,closed,recovered)
    print('Ridge',len(rays),'samples, median error',round(statistics.median(errors),2),
          'max',round(max(errors),2),'first transition',swaps[0])
