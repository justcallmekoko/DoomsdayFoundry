"""Check the packed and vanilla gallery shots at 1280 x 720."""
import sys
from pathlib import Path

import numpy as np
from PIL import Image


def capture(folder,frame):
    with Image.open(folder/'frames'/f'frame-{frame}.png') as image:
        assert image.size==(1280,720)
        return np.asarray(image.convert('RGB'),dtype=np.int16)


def difference(a,b,x,y,w,h):
    delta=np.abs(a[y:y+h,x:x+w]-b[y:y+h,x:x+w])
    return (delta.max(axis=2)>20).mean()


packed,vanilla=map(Path,sys.argv[1:3])
items=capture(packed,90)
plain=capture(vanilla,90)
# The raw lump has large exposed mineral faces instead of a few flecks in stone.
r,g,b=items[170:450,235:505].transpose(2,0,1)
assert ((g>b+45)&(r>b+32)).mean()>.16, "Raw uranium sprite missing"
for x in (200,730):
    assert difference(items,plain,x,120,340,340)>.10
    assert difference(capture(packed,142),capture(vanilla,142),x,120,340,340)<.01
cave,control=capture(packed,330),capture(vanilla,330)
assert difference(cave,control,340,275,190,185)>.10, "Missing uranium texture"
assert difference(cave,control,750,275,190,185)<.01, "Emerald ore changed"
print("Custom uranium, vanilla emeralds and pack fallback verified")

if len(sys.argv)>3:
    catalog=Path(sys.argv[3])
    icons=[]
    for frame in (90,235,142):
        page=capture(catalog,frame)
        for y in (201,467):
            for x in (210,425,640,855,1070):
                if frame==142 and (x,y)!=(1070,467):continue
                icon=page[y-70:y+70,x-70:x+70]
                r,g,b=icon.transpose(2,0,1)
                assert ((r>160)&(g<40)&(b>160)).mean()<.01, ("Missing model",frame,x,y)
                assert (icon.max(axis=2)-icon.min(axis=2)>22).mean()>.03, ("Empty slot",frame,x,y)
                for other in icons:
                    assert difference(icon,other,0,0,140,140)>.04, ("Duplicate model",frame,x,y)
                icons.append(icon)
    print("Verified 21 distinct workshop displays")
