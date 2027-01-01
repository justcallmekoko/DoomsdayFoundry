"""Build heartbeat cues and optionally extract clicks from the CC0 Eberline recording."""
from pathlib import Path
import sys
import numpy as np
import subprocess

rate=48000
out=Path(__file__).with_name('sounds')
out.mkdir(exist_ok=True)

def save(name,x):
    samples=(x*(.82/max(abs(x)))).astype('<f4')
    subprocess.run(['ffmpeg','-loglevel','error','-y','-f','f32le','-ar',str(rate),'-ac','1','-i','-',
                    '-c:a','libvorbis','-q:a','6',out/(name+'.ogg')],input=samples.tobytes(),check=True)

# Procedural rolling stone and a low, decaying pressure thump.
rng=np.random.default_rng(316)
t=np.arange(rate*7)/rate
f=np.fft.rfftfreq(t.size,1/rate)
def noise(centre,width):
    band=np.exp(-.5*((f-centre)/width)**2)
    x=np.fft.irfft(np.fft.rfft(rng.standard_normal(t.size))*band)
    return x/np.std(x)
env=(1-np.exp(-90*t))*np.exp(-.57*t)*np.minimum(1,(7-t)*2)
wave=env*(noise(61,21)+.42*noise(116,44)+.16*noise(345,110)*np.exp(-t))
wave+=2.7*env*np.exp(-4*t)*np.sin(2*np.pi*(46*t+2.8*(1-np.exp(-6*t))))
for start in rng.uniform(.12,4.6,64):
    u=np.maximum(0,t-start)
    wave+=rng.uniform(.1,.6)*np.exp(-start*.55-30*u)*np.sin(2*np.pi*rng.uniform(90,750)*u)
save('rumble',wave)

# A soft low thump and quieter second beat. Keep a small harmonic for laptop speakers.
t=np.arange(rate)/rate
for name,beats in [('pulse',[.04]),('pulse_fast',[.04,.54])]:
    wave=np.zeros_like(t)
    for beat in beats:
        for dt,vol,f in [(0,1,58),(.155,.54,72)]:
            u=np.maximum(0,t-beat-dt)
            phase=2*np.pi*(f*u-46*u*u)
            wave+=vol*np.exp(-22*u)*(1-np.exp(-130*u))*(np.sin(phase)+.12*np.sin(2*phase))
    save(name,wave)

if len(sys.argv)>1:
    # cookies+policy, Geiger counter clicks (MED), CC0
    # https://freesound.org/people/cookies%2Bpolicy/sounds/555923/
    raw=subprocess.check_output(['ffmpeg','-v','error','-i',sys.argv[1],'-ac','1','-ar',str(rate),'-f','f32le','-'])
    x=np.frombuffer(raw,dtype='<f4')
    peaks=np.abs(x[:len(x)//48*48].reshape(-1,48)).max(axis=1)
    chosen=[]
    for ms in np.flatnonzero(peaks>.25*peaks.max()):
        if ms<60 or ms+80>=len(peaks) or (chosen and ms-chosen[-1]<300):continue
        if max(peaks[ms-35:ms-3])>.07*peaks[ms] or max(peaks[ms+15:ms+60])>.1*peaks[ms]:continue
        chosen.append(ms)
        if len(chosen)==6:break
    assert len(chosen)==6,chosen
    # A short, hollow detector-speaker response with a small low knock.
    rng=np.random.default_rng(21)
    taps=[]
    for ms in chosen:
        clip=x[(ms-2)*48:(ms+18)*48].copy()
        start=np.argmax(abs(clip)>.12*max(abs(clip)))
        clip=clip[max(0,start-8):][:720]
        u=np.arange(len(clip))/rate
        f=rng.uniform(2980,3300)
        attack=clip/max(abs(clip))*np.exp(-u*490)
        ring=np.sin(2*np.pi*u*f)*np.exp(-u*980)
        body=np.sin(2*np.pi*u*415)*np.exp(-u*390)
        tap=.45*attack+.76*ring+.32*body
        taps.append(tap/max(abs(tap)))
    # One packet can play up to eight irregularly spaced clicks in a 50 ms tick.
    for count in range(1,9):
        for i in range(6):
            wave=np.zeros(3120)
            offsets=np.sort(rng.integers(0,2400-(count-1)*130,count))+np.arange(count)*130
            for j,at in enumerate(offsets):
                tap=taps[i if j==0 else rng.integers(len(taps))]
                wave[at:at+len(tap)]+=rng.uniform(.72,1)*tap
            save(('geiger_' if count==1 else f'geiger{count}_')+str(i),wave)
