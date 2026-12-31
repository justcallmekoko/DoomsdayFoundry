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
    for i,ms in enumerate(chosen):
        clip=x[(ms-2)*48:(ms+35)*48].copy()
        clip[:48]*=np.linspace(0,1,48)
        clip[-480:]*=np.linspace(1,0,480)
        # Offset the transients within a game tick for sub-tick variation.
        save('geiger_'+str(i),np.pad(clip,(i*384,0)))
    print('Click offsets in milliseconds',chosen)
