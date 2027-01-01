"""Build the multiplayer client profile from release assets only."""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import json

here = Path(__file__).resolve().parent
root = here.parents[1]
out = root / 'build/ashfall'
pack = 'DoomsdayFoundry-resources.zip'
dh = """[client.advanced.graphics.genericRendering]
enableCloudRendering = false
[client.advanced.graphics.quality]
lodChunkRenderDistanceRadius = 256
"""

def build():
    fx = out / 'ashfallfx.jar'
    with ZipFile(fx) as jar:
        meta = json.loads(jar.read('fabric.mod.json'))
        for file in (here/'resources').rglob('*'):
            if file.is_file() and jar.read(file.relative_to(here/'resources').as_posix())!=file.read_bytes():
                raise ValueError('Rebuild FX with the release resources')
        for name in jar.namelist():
            if name.endswith('.class'):
                source = name.split('$')[0].removesuffix('.class')+'.java'
                if not (here/'src'/source).is_file():
                    raise ValueError(f'Unexpected FX class: {name}')
        if meta['id'] != 'ashfallfx' or meta['depends']['minecraft'] != '26.4.1':
            raise ValueError('Build the Minecraft 26.4.1 FX jar first')
        if meta != json.loads((here/'resources/fabric.mod.json').read_bytes()):
            raise ValueError('Rebuild the FX jar')
    version = meta['version']
    index = dict(formatVersion=1, game='minecraft', name='DoomsdayFoundry Client',
                 versionId=version, summary='Multiplayer FX, textures, sound and 256-chunk Distant Horizons',
                 dependencies={'minecraft':'26.4.1','fabric-loader':'0.20.1'},
                 files=json.loads((here/'modrinth.json').read_bytes()))
    target = out / f'DoomsdayFoundry-Client-{version}.mrpack'
    resources = (root/'packs/foundry.zip').read_bytes()
    if resources != (out/pack).read_bytes():
        raise ValueError('Build the matching resource pack')
    with ZipFile(target,'w') as z:
        def add(name, data):
            z.writestr(ZipInfo(name), data, compress_type=ZIP_DEFLATED)
        add('modrinth.index.json',json.dumps(index,indent=2))
        add('overrides/mods/ashfallfx.jar',fx.read_bytes())
        add('overrides/config/DistantHorizons.toml',dh)
        add('overrides/resourcepacks/'+pack,resources)
        add('overrides/options.txt',f'version:5141\npreferredGraphicsBackend:"opengl"\nresourcePacks:["file/{pack}"]\n')
    return target

if __name__ == '__main__':
    print(build())
