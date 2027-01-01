"""Build the optional DoomsdayFoundry server resource pack. No game assets needed."""
import hashlib
import json
import struct
import zipfile
import zlib
from pathlib import Path

# Only mineral pixels are supplied. The client resolves both stone faces.
palette = dict(zip(".abcdefgh", (
    "00000000","343515ff","545812ff","7f920eff","a9ce12ff","d2ef29ff","e9ff68ff","faffb2ff","ffffeaff")))
ore = [
    "................",
    "................",
    "..ab............",
    ".adfa.....ab....",
    ".becb...abfda...",
    "..a....acgfea...",
    ".......aeddb....",
    ".......bca......",
    ".......a........",
    ".............ba.",
    "....aba.....cfea",
    "..acgfda....bdb.",
    ".bdeedb......a..",
    "..bca...........",
    "................",
    "................",
]
def model(name):
    return dict(type='minecraft:model',model=name)


def vanilla(base):
    # Preserve the original function of the shared vanilla carriers.
    def case(prop,cases,default):
        return dict(type='minecraft:select',property='minecraft:'+prop,
                    cases=[dict(when=k,model=v) for k,v in cases],fallback=default)
    def cond(prop,yes,no,**args):
        return dict(type='minecraft:condition',property='minecraft:'+prop,on_true=yes,on_false=no,**args)
    if base in ('compass','clock'):
        clock=base=='clock'
        n=64 if clock else 32
        entries=[dict(threshold=max(0,i-.5),model=model(f'minecraft:item/{base}_{(i+(0 if clock else 16))%n:02d}')) for i in range(n+1)]
        def dial(s):
            return dict(type='minecraft:range_dispatch',entries=entries,scale=n,
                        property='minecraft:time' if clock else 'minecraft:compass',
                        **({'source':s} if clock else {'target':s}))
        if clock:return case('context_dimension',[('minecraft:overworld',dial('daytime'))],dial('random'))
        return cond('has_component',dial('lodestone'),dial('spawn'),component='minecraft:lodestone_tracker')
    if base.startswith('leather_'):
        def leather(suffix):
            return dict(model('minecraft:item/'+base+suffix),tints=[dict(type='minecraft:dye',default=-6265536)])
        names='quartz iron netherite redstone copper gold emerald diamond lapis amethyst resin'.split()
        return case('trim_material',[('minecraft:'+n,leather('_'+n+'_trim')) for n in names],leather(''))
    if base=='trident':
        def spear(s):
            return dict(type='minecraft:special',base='minecraft:item/trident_'+s,model=dict(type='minecraft:trident'))
        transform=dict(translation=[0,0,0],scale=[1,-1,-1],left_rotation=[0,0,0,1],right_rotation=[0,0,0,1])
        return case('display_context',[(['gui','ground','fixed','on_shelf'],model('minecraft:item/trident'))],
                    cond('using_item',spear('throwing'),spear('in_hand'),transformation=transform))
    kind='block' if base in ('blast_furnace','lodestone','end_rod','deepslate_emerald_ore','polished_blackstone','quartz_block','iron_block','redstone_block','reinforced_deepslate') else 'item'
    return model(f'minecraft:{kind}/{base}')


carriers=dict(vein='deepslate_emerald_ore',uranium='deepslate_emerald_ore',crystal='emerald',tainted='rotten_flesh',
    antirad='honey_bottle',counter='clock',receiver='compass',hood='leather_helmet',coat='leather_chestplate',
    pants='leather_leggings',boots='leather_boots',centrifuge='blast_furnace',pad='lodestone',
    engine='fire_charge',guidance='ender_eye',frame='iron_bars',warhead='nether_star',
    rocket='firework_rocket',missile='firework_rocket',icbm='end_rod',mirv='trident',
    computer='redstone_block',deck='polished_blackstone',nozzle='reinforced_deepslate',body='quartz_block',
    collar='iron_block',nose='redstone_block')


def assets(write):
    import foundry_art as art
    sounds={}
    for name in ['rumble','pulse','pulse_fast','geiger',*[f'geiger{i}' for i in range(2,9)]]:
        variants=[name+'_'+str(i) for i in range(6)] if name.startswith('geiger') else [name]
        for variant in variants:
            file=variant+'.ogg'
            write('assets/ashfall/sounds/'+file,(Path(__file__).with_name('sounds')/file).read_bytes())
        sounds[name]=dict(sounds=['ashfall:'+variant for variant in variants])
    write('assets/ashfall/sounds.json',sounds)
    colors={k:v+'ff' if len(v)==6 else v for k,v in art.INK.items()}
    def texture(path,t):
        drawn=Path(__file__).with_name('art')/(path+'.png')
        write('assets/ashfall/textures/'+path+'.png',drawn.read_bytes() if drawn.exists() else png(t.rows,colors))
    def define(path,parent,**textures):
        write(f'assets/ashfall/models/{path}.json',dict(parent='minecraft:'+parent,
              textures={k:'ashfall:'+v for k,v in textures.items()}))
    items=art.goods()
    for k,t in items.items():
        texture('item/'+k,t)
        define('item/'+k,'item/generated',layer0='item/'+k)
    for k,t in art.panels().items():texture('block/'+k,t)
    write('assets/ashfall/textures/block/uranium.png',png(ore,palette))
    faces=('north','south','east','west','up','down')
    def cube(delta,layer):
        return {'from':[-delta]*3,'to':[16+delta]*3,'faces':{
            face:dict(uv=[0,0,16,16],texture='#'+('top' if layer=='side' and face in ('up','down') else layer))
            for face in faces}}
    write('assets/ashfall/models/block/uranium.json',dict(
        parent='minecraft:block/block',
        textures=dict(side='minecraft:block/deepslate',top='minecraft:block/deepslate_top',
                      vein='ashfall:block/uranium',particle='minecraft:block/deepslate'),
        elements=[cube(0,'side'),cube(.02,'vein')]))
    for k in ['deck','nozzle','body','collar','nose']:
        define('block/'+k,'block/cube_all',all='block/'+k)
    define('block/centrifuge','block/orientable',front='block/control',side='block/vent',top='block/rotor')
    define('block/pad','block/cube_bottom_top',bottom='block/deck',side='block/skirt',top='block/pad_top')
    for slot in ['humanoid','humanoid_leggings']:
        texture('entity/equipment/'+slot+'/hazmat',art.suit(slot=='humanoid_leggings'))
    write('assets/ashfall/equipment/hazmat.json',dict(layers={s:[dict(texture='ashfall:hazmat')] for s in ['humanoid','humanoid_leggings']}))
    roots={}
    for key,base in carriers.items():
        if base not in roots:roots[base]=vanilla(base)
        kind='item' if key in items else 'block'
        roots[base]=dict(type='minecraft:condition',property='minecraft:component',predicate='minecraft:custom_data',
                         value={'ashfall':key},on_true=model('ashfall:block/uranium' if key=='vein' else f'ashfall:{kind}/{key}'),on_false=roots[base])
    for key,base in [('collar','quartz_block'),('nozzle','polished_blackstone')]:
        roots[base]=dict(type='minecraft:condition',property='minecraft:component',predicate='minecraft:custom_data',
                         value={'ashfall':key},on_true=model('ashfall:block/'+key),on_false=roots[base])
    from centrifuge_ui import panel
    panel(write,png,roots,model)
    for base,root in roots.items():write(f'assets/minecraft/items/{base}.json',dict(model=root))

def png(rows,palette):
    def chunk(kind,data):
        return struct.pack(">I",len(data))+kind+data+struct.pack(">I",zlib.crc32(kind+data))
    width=len(rows[0])
    assert all(len(row)==width for row in rows)
    pixels=b"".join(bytes.fromhex("00"+"".join(palette[k] for k in row)) for row in rows)
    return (bytes.fromhex("89504e470d0a1a0a")+
            chunk(b"IHDR",struct.pack(">IIBBBBB",width,len(rows),8,6,0,0,0))+
            chunk(b"IDAT",zlib.compress(pixels,9))+chunk(b"IEND",b""))


def build(out):
    out.mkdir(parents=True,exist_ok=True)
    path=out/"DoomsdayFoundry-resources.zip"
    with zipfile.ZipFile(path,"w") as pack:
        def write(name,obj):
            data=obj if isinstance(obj,bytes) else json.dumps(obj,indent=2).encode()
            pack.writestr(zipfile.ZipInfo(name),data,compress_type=zipfile.ZIP_DEFLATED)
        write("pack.mcmeta",{"pack":{"description":"DoomsdayFoundry | Workshop","min_format":[104,0],"max_format":[104,0]}})
        write("pack.png",(Path(__file__).with_name("resources")/"icon.png").read_bytes())
        assets(write)
    digest=hashlib.sha1(path.read_bytes()).hexdigest()
    (out/"resource-pack-sha1.txt").write_text(digest+"\n")
    print(path,digest)


if __name__=="__main__":
    build(Path(__file__).resolve().parents[1]/"build/ashfall")
