"""Build the optional DoomsdayFoundry server resource pack. No game assets needed."""
import hashlib
import json
import struct
import zipfile
import zlib
from pathlib import Path

# Original 16-pixel art. Transparent pixels occur only on the crystal.
palette = dict(zip(".0123456abcdefgh", (
    "00000000","171720ff","262632ff","32333fff","40414cff","50525aff","60626aff","73757bff",
    "343515ff","545812ff","7f920eff","a9ce12ff","d2ef29ff","e9ff68ff","faffb2ff","ffffeaff")))
ore = [
    "1122233321001222",
    "3434555432123454",
    "21ab123322343332",
    "0adfa00112ab2110",
    "1becb345abfda122",
    "32a2454acgfea344",
    "4311321aeddb1343",
    "2210001bca012322",
    "1134542a11333110",
    "5433221144345ba2",
    "3112aba23222cfea",
    "12acgfda1011bdb1",
    "1bdeedb234431a12",
    "32bca11333221234",
    "2101122110001222",
    "4455443223445443",
]
crystal = [
    ".........0......",
    "........0g0.....",
    ".......0hfe0....",
    "......0gffdc0...",
    "......0hgfdc0...",
    "..00..0gfedb0...",
    ".0hg00gffedb0.0.",
    ".0ffg0gfeedb00g0",
    "..0ef0gfeedb0ge0",
    "..0de0feedd0gfc0",
    "...0d0feddc0fec0",
    "...0c0eddc0feb0.",
    "....0cddcb0ecb0.",
    ".....0bcb0ccb0..",
    "......0abbb00...",
    ".......0000.....",
]


def png(rows):
    def chunk(kind,data):
        return struct.pack(">I",len(data))+kind+data+struct.pack(">I",zlib.crc32(kind+data))
    assert len(rows)==16 and all(len(row)==16 for row in rows)
    pixels=b"".join(bytes.fromhex("00"+"".join(palette[k] for k in row)) for row in rows)
    return (bytes.fromhex("89504e470d0a1a0a")+
            chunk(b"IHDR",struct.pack(">IIBBBBB",16,16,8,6,0,0,0))+
            chunk(b"IDAT",zlib.compress(pixels,9))+chunk(b"IEND",b""))


def build(out):
    out.mkdir(parents=True,exist_ok=True)
    path=out/"DoomsdayFoundry-resources.zip"
    with zipfile.ZipFile(path,"w") as pack:
        def write(name,obj):
            data=obj if isinstance(obj,bytes) else json.dumps(obj,indent=2).encode()
            pack.writestr(zipfile.ZipInfo(name),data,compress_type=zipfile.ZIP_DEFLATED)
        write("pack.mcmeta",{"pack":{"description":"DoomsdayFoundry | Uranium","min_format":[104,0],"max_format":[104,0]}})
        for key,base,kind,parent,slot,rows in [
            ("uranium","deepslate_emerald_ore","block","block/cube_all","all",ore),
            ("crystal","emerald","item","item/generated","layer0",crystal)]:
            art=f"{kind}/{key}"
            write(f"assets/ashfall/textures/{art}.png",png(rows))
            write(f"assets/ashfall/models/{art}.json",{
                "parent":"minecraft:"+parent,"textures":{slot:"ashfall:"+art}})
            write(f"assets/minecraft/items/{base}.json",{"model":{
                "type":"minecraft:select","property":"minecraft:component","component":"minecraft:custom_data",
                "cases":[{"when":{"ashfall":key},"model":{"type":"minecraft:model","model":"ashfall:"+art}}],
                "fallback":{"type":"minecraft:model","model":f"minecraft:{kind}/{base}"}}})
    digest=hashlib.sha1(path.read_bytes()).hexdigest()
    (out/"resource-pack-sha1.txt").write_text(digest+"\n")
    print(path,digest)


if __name__=="__main__":
    build(Path(__file__).resolve().parents[1]/"build/ashfall")
