"""Summarize paired surface observations and find wholly enclosed 8-connected biome patches."""
import csv,sys,json
from collections import Counter
from pathlib import Path
import numpy as np
from scipy.ndimage import label,binary_dilation
report=Path(sys.argv[1])
def read(name):
    with (report/(name+'.csv')).open() as f:
        return {(int(x),int(z)):(int(y),bio.removeprefix('minecraft:'),block,wet=='true')
            for x,z,y,bio,block,wet in csv.reader(f)}
a=read('before')
b=read('after') if (report/'after.csv').exists() else {}
bio=np.full((481,481),'',dtype='<U80')
for (x,z),row in a.items():bio[z-125,x+240]=row[1]
def stats(coords):
    land=[k for k in coords if not a[k][3]]
    matched=[k for k in land if k in b]
    changed=[k for k in matched if (a[k][0],a[k][2])!=(b[k][0],b[k][2])]
    return dict(columns=len(coords),dry=len(land),matched=len(matched),changed=len(changed),
        lower=sum(a[k][0]>b[k][0] for k in changed),surfaces=dict(Counter(b[k][2] for k in changed).most_common()))
results=[]
for name in np.unique(bio):
    if not name:continue
    ids,n=label(bio==name,np.ones((3,3)))
    for i in np.flatnonzero(np.bincount(ids.ravel())>=64):
        if i==0:continue
        z,x=np.where(ids==i)
        if min(z.min(),x.min(),480-z.max(),480-x.max())==0:continue
        if (binary_dilation(ids==i,np.ones((3,3)))&(bio=='')).any():continue
        keys=list(zip((x-240).tolist(),(z+125).tolist()))
        results.append(dict(biome=str(name),bounds=[int(x.min()-240),int(z.min()+125),int(x.max()-240),int(z.max()+125)],**stats(keys)))
results.sort(key=lambda d:-d['dry'])
data=dict(total=stats(a),patches=results)
if b:
    assert len(a)==481**2 and a.keys()==b.keys(), "Incomplete survey"
    assert data['total']['changed']>0, "No surface changes"
    # Paired, dry 5x5 plots in the standard survey world. The exposed plot
    # sits on the rim and the second is below it on the ravine floor.
    def plot(left):
        return stats([(x,z) for x in range(left,left+5) for z in range(354,359)])
    data['exposed']=plot(64)
    data['sheltered']=plot(96)
print({k:v for k,v in data['total'].items() if k!='surfaces'})
for d in results[:10]:print({k:v for k,v in d.items() if k!="surfaces"})
(report/'measurement.json').write_text(json.dumps(data,indent=2))
