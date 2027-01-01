"""Pixel artwork for the 9x4 centrifuge. Coordinates are in vanilla GUI pixels."""
# Five-bit rows keep labels legible at GUI scale one.
letters = {
    'A':[14,17,17,31,17,17,17], 'B':[30,17,17,30,17,17,30],
    'C':[15,16,16,16,16,16,15], 'D':[30,17,17,17,17,17,30],
    'E':[31,16,16,30,16,16,31], 'F':[31,16,16,30,16,16,16],
    'G':[15,16,16,23,17,17,15], 'H':[17,17,17,31,17,17,17],
    'I':[7,2,2,2,2,2,7], 'K':[17,18,20,24,20,18,17],
    'L':[16,16,16,16,16,16,31], 'M':[17,27,21,21,17,17,17],
    'N':[17,25,25,21,19,19,17], 'O':[14,17,17,17,17,17,14],
    'P':[30,17,17,30,16,16,16], 'R':[30,17,17,30,20,18,17],
    'S':[15,16,16,14,1,1,30], 'T':[31,4,4,4,4,4,4],
    'U':[17,17,17,17,17,17,14], 'Z':[31,1,2,4,8,16,31],
}
colors = dict(zip('.abcdefghijklmno', (
    '00000000','20252aff','343b41ff','4f5960ff','899198ff','c6c6c6ff',
    'f6f6f6ff','ffbe4fff','b16d29ff','bef6d4ff','458273ff','757575ff',
    '13181cff','ffffff00','e69d36ff','83deb3ff')))


def panel(write,png,roots,model):
    canvas=[['.']*170 for _ in range(88)]
    def rect(x,y,w,h,c):
        for row in range(y,y+h):
            for col in range(x,x+w):
                canvas[row-3][col-3]=c
    def text(cx,y,label,color):
        width=sum(4 if c=='I' else 6 for c in label)-1
        x=cx-width//2
        for c in label:
            for j,row in enumerate(letters[c]):
                for i in range(5):
                    if row & (16>>i):rect(x+i-(2 if c=='I' else 0),y+j,1,1,color)
            x+=4 if c=='I' else 6
    rect(3,3,170,88,'e')
    rect(3,3,170,12,'a')
    for x in range(5,171):
        if abs(x-88)>35:
            for y in range(5,13):
                if (x+y)%10<5:rect(x,y,1,1,'g')
    text(88,5,'CENTRIFUGE','f')
    # Each input is directly below its icon, quantity and label.
    for x,label in [(16,'ORE'),(52,'SHARD'),(88,'BLAZE')]:
        rect(x-13,16,27,21,'b')
        rect(x-13,16,27,1,'a')
        width=27 if label=='ORE' else 33
        rect(x-width//2,37,width,12,'a')
        text(x,39,label,'f')
        rect(x-1,52,3,10,'b')
        for y in range(6):rect(x-5+y,60+y,11-2*y,1,'b')
        rect(x-11,69,22,22,'f')
        rect(x-11,69,21,21,'k')
        rect(x-10,70,20,20,'a')
        rect(x-8,72,16,16,'.')
        rect(x-9,89,18,1,'h')
    for x in (34,70):
        rect(x-3,79,7,2,'k')
        rect(x,77,2,6,'k')
    rect(106,16,1,74,'k')
    rect(107,16,1,74,'f')
    rect(110,16,28,33,'b')
    rect(110,37,28,12,'a')
    text(124,39,'TIME','g')
    rect(143,16,30,75,'j')
    rect(144,17,28,73,'a')
    text(158,39,'TAKE','i')
    rect(148,68,24,22,'j')
    rect(149,69,22,21,'i')
    rect(150,70,20,20,'a')
    rect(152,72,16,16,'.')
    # Small collection tray above the output.
    rect(151,30,15,2,'i')
    for x in (151,164):rect(x,27,2,4,'i')
    rect(158,19,2,9,'i')
    for y in range(4):rect(155+y,25+y,7-2*y,1,'i')
    rect(158,52,3,10,'i')
    for y in range(6):rect(154+y,60+y,11-2*y,1,'i')
    for x in (16,52,88,124):rect(x-8,18,16,16,'.')
    rect(116,72,16,16,'.')
    write('assets/ashfall/textures/font/centrifuge.png',png(canvas,colors))
    write('assets/ashfall/font/centrifuge.json',dict(providers=[
        dict(type='space',advances={chr(0xe000):-5}),
        dict(type='bitmap',file='ashfall:font/centrifuge.png',ascent=10,height=88,chars=[chr(0xe001)])]))
    write('assets/ashfall/lang/en_us.json',{'ashfall.menu.centrifuge':'%s','ashfall.menu.loader':'%s','ashfall.map.tile':'%s'})
    # Nine separately tinted subpixels per clickable map cell. Each bitmap's
    # advance is its rightmost opaque column + one, so rewind before the next.
    dots=[['.']*81 for _ in range(9)]
    for n in range(9):
        for y in range(3):
            for x in range(3):dots[n//3*3+y][n*9+n%3*3+x]='f'
    write('assets/ashfall/textures/font/map.png',png(dots,colors))
    write('assets/ashfall/font/map.json',dict(providers=[
        dict(type='space',advances={chr(0xe020+i):-v for i,v in enumerate([4,7,10,1])}),
        dict(type='bitmap',file='ashfall:font/map.png',ascent=8,height=9,chars=[''.join(chr(0xe010+i) for i in range(9))])]))
    canvas=[['b']*170 for _ in range(70)]
    rect(3,3,170,14,'a')
    for x in range(6,170):
        if abs(x-88)>35:
            for y in range(6,14):
                if (x+y)%10<5:rect(x,y,1,1,'g')
    text(88,6,'LAUNCHER','f')
    text(36,32,'INSERT','f')
    text(36,43,'MISSILE','g')
    text(139,32,'ONE','f')
    text(139,43,'ROCKET','g')
    for i in range(7):
        rect(62+i,37+i,2,14-2*i,'g')
        rect(112-i,37+i,2,14-2*i,'g')
    rect(72,28,32,32,'a')
    rect(75,31,26,26,'g')
    rect(77,33,22,22,'a')
    rect(80,36,16,16,'.')
    rect(6,67,164,2,'c')
    write('assets/ashfall/textures/font/loader.png',png(canvas,colors))
    write('assets/ashfall/font/loader.json',dict(providers=[
        dict(type='space',advances={chr(0xe000):-5}),
        dict(type='bitmap',file='ashfall:font/loader.png',ascent=10,height=70,chars=[chr(0xe001)])]))
    canvas=[['a']*16 for _ in range(16)]
    rect(4,4,14,14,'c')
    rect(5,5,12,9,'l')
    rect(6,6,10,7,'j')
    rect(10,6,1,7,'o')
    rect(6,9,10,1,'o')
    rect(12,7,2,2,'g')
    for x in (6,8,10,12,15):rect(x,15,1,2,'g' if x==15 else 'e')
    write('assets/ashfall/textures/block/computer.png',png(canvas,colors))
    write('assets/ashfall/models/block/computer.json',dict(parent='minecraft:block/cube_all',
        textures={'all':'ashfall:block/computer'}))
    # The vanilla glass carriers keep a usable fallback without a resource pack.
    def sprite(key,carrier,pixels):
        path='item/ui/'+key
        write('assets/ashfall/textures/'+path+'.png',png(pixels,colors))
        write('assets/ashfall/models/'+path+'.json',dict(parent='minecraft:item/generated',
              textures=dict(layer0='ashfall:'+path)))
        base=carrier+'_stained_glass_pane'
        roots[base]=dict(type='minecraft:condition',property='minecraft:component',
            predicate='minecraft:custom_data',value={'foundry_ui':key},
            on_true=model('ashfall:'+path),on_false=roots.get(base,model('minecraft:item/'+base)))
    sprite('panel','gray',['.'*16]*16)
    for n in range(17):
        pixels=[['.']*16 for _ in range(16)]
        for x in range(16):
            height=3 if x<9 else 15-x
            for y in range(7-height,9+height):
                pixels[y][x]='a' if y in (7-height,8+height) or x in (0,15) else (
                    'o' if n==16 else 'g' if x<n else 'd')
        sprite('flow'+str(n),'black' if n==0 else 'lime' if n==16 else 'yellow',pixels)
