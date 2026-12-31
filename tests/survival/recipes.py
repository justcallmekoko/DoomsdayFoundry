"""Export the server test snapshot and expand vanilla recipe dependencies."""
import json,zipfile
from pathlib import Path
from collections import Counter
from math import ceil

here=Path(__file__).resolve().parent
root=here.parents[1]

def export():
    data=json.loads((root/'build/ashfall/survival-inputs.json').read_text())
    version=data['minecraft']
    vanilla={}
    with zipfile.ZipFile(root/f'.tools/field-lab/versions/{version}/server-{version}.jar') as jar:
        for item in ('iron_block redstone_block piston lodestone chiseled_stone_bricks stone_brick_slab '
                     'stone_bricks polished_blackstone netherite_ingot ender_eye compass blaze_powder').split():
            spec=json.loads(jar.read(f'data/minecraft/recipe/{item}.json'))
            assert spec['result']['id']=='minecraft:'+item
            items=spec.get('ingredients') or [spec['key'][k] for k in ''.join(spec['pattern']) if k!=' ']
            vanilla[item]=[spec['result'].get('count',1),dict(Counter(k.split(':')[-1] for k in items))]
        def pools(mob):
            return json.loads(jar.read('data/minecraft/loot_table/entities/'+mob+'.json'))['pools']
        drops={}
        for mob in ['enderman','blaze']:
            entry=pools(mob)[0]['entries'][0]
            count=entry['modifier'][0]['count']
            assert (count['type'],count['min'],count['max'])==('minecraft:uniform',0,1)
            drops[entry['name'].split(':')[1]]=.5
        skull=next(pool for pool in pools('wither_skeleton')
                   if pool['entries'][0]['name']=='minecraft:wither_skeleton_skull')
        drops['skull']=next(c['unenchanted_chance'] for c in skull['condition']['terms'] if 'unenchanted_chance' in c)
    return dict(data,vanilla=vanilla,drops=drops)

def plan(data,route,salvage,kg):
    # Each path makes exactly one final vehicle. Credit a single recovered kit once.
    mod=data['recipes']
    credit=Counter(frame=1,engine=1,guidance=1,crystal=1) if salvage else Counter()
    stock=Counter()
    steps=[]
    def make(item,n=1):
        used=min(n,credit[item])
        credit[item]-=used
        n-=used
        if not n:return
        if item in mod:
            for _ in range(n):
                for key,count in mod[item].items():
                    make(key,kg if (item,key)==('warhead','crystal') else count)
                steps.append(item)
        elif item in data['vanilla']:
            size,recipe=data['vanilla'][item]
            batches=ceil(n/size)
            for key,count in recipe.items():make(key,count*batches)
            credit[item]+=size*batches-n
        else:stock[item]+=n
    heads=3 if route=='mirv' else 1
    if salvage:make('receiver')
    if kg*heads>int(salvage):
        make('counter')
        make('centrifuge')
    make('warhead')
    first=stock.copy()
    for _ in range(heads-1):make('warhead')
    credit['warhead']=heads
    if not salvage:make('pad')
    make(route)
    assert steps.count('warhead')==heads and steps.count('crystal')==kg*heads-int(salvage)
    return first,stock-first,steps
