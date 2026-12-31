"""Regenerate the four original mono gameplay cues with NumPy, SciPy and FFmpeg."""
from pathlib import Path
import numpy as np
from scipy.signal import butter,sosfilt
import subprocess

rate=44100
rng=np.random.default_rng(42)
out=Path(__file__).with_name('sounds')
out.mkdir(exist_ok=True)

def noise(t,lo,hi):
    filt=butter(3,[lo,hi],fs=rate,btype='bandpass',output='sos')
    return sosfilt(filt,rng.normal(size=len(t)))

def save(name,x):
    samples=(x*(.82/max(abs(x)))).astype('<f4')
    subprocess.run(['ffmpeg','-loglevel','error','-y','-f','f32le','-ar',str(rate),'-ac','1','-i','-',
                    '-c:a','libvorbis','-q:a','5',out/(name+'.ogg')],input=samples.tobytes(),check=True)

t=np.arange(rate)/rate
for name,beats in [('pulse',[.04]),('pulse_fast',[.04,.54])]:
    wave=np.zeros_like(t)
    for beat in beats:
        for dt,vol,f in [(0,1,78),(.155,.66,105)]:
            u=np.maximum(0,t-beat-dt)
            wave+=vol*np.exp(-27*u)*(1-np.exp(-280*u))*(np.sin(6.283*u*(f-95*u))+.22*np.sin(12.56*u*f))
    save(name,wave)
t=np.arange(2*rate)/rate
save('breath',noise(t,450,2000)*np.exp(-((t-.36)/.19)**2)+
     noise(t,170,1120)*np.exp(-((t-1.19)/.35)**2)*1.1+noise(t,290,390)*np.exp(-((t-1.3)/.28)**2)*.9)
wave=noise(t,650,1900)*np.exp(-((t-.16)/.09)**2)*.25
for delay,vol in [(.32,1),(.68,.63)]:
    u=np.maximum(0,t-delay)
    voice=np.sin(6.283*(172*u-80*u*u+.045*np.sin(116*u)))
    wave+=vol*(1-np.exp(-290*u))*np.exp(-10*u)*(noise(t,330,2650)*(1+.55*voice)+
          .68*noise(t,430,750)+.35*np.tanh(3*voice)+.2*noise(t,2000,5800))
save('cough',wave[:rate*5//4])
