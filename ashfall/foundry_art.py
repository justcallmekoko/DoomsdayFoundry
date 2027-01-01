"""Pixel art for the server pack. PNGs in ashfall/art, generated with PixelLab, replace matching tiles here."""
from math import hypot

INK=dict(zip(" .0123456789abcdefgkmnpqrstuvwxyz",
    "00000000 10151e 18202a 26303d 364355 4e6171 758896 a3b6bc d3e1df fff9dd 64322b a64432 d95432 fa8040 ffc456 fde888 755024 b16a15 db9314 f9bb22 ffe55a 0a404b 0c778c 27b3ba 74e9de b8fff1 445516 85af13 c4ef26 f3ff94 5f2946 943958 f17978".split()))
INK.update({'!':'ff422e','+':'c73620','*':'fffaac','~':'329d61'})

class Tile:
    def __init__(self,n=16,h=None,fill=" "):
        self.w=n
        self.h=h or n
        self.rows=[[fill]*n for _ in range(self.h)]
    def box(self,x,y,X,Y,c):
        for j in range(y,Y+1):
            for i in range(x,X+1):
                self.rows[j][i]=c
        return self
    def dot(self,x,y,c):
        self.rows[y][x]=c
        return self
    def line(self,x,y,X,Y,c):
        n=max(1,abs(x-X),abs(y-Y))
        for i in range(n+1):
            self.dot(round(x+(X-x)*i/n),round(y+(Y-y)*i/n),c)
        return self
    def disk(self,x,y,r,c):
        for j in range(self.h):
            for i in range(self.w):
                if hypot(i-x,j-y)<=r:self.dot(i,j,c)
        return self
    def bevel(self,x,y,X,Y,p):
        a,b,c=p
        return self.box(x,y,X,Y,c).box(x,y,X-1,Y-1,a).box(x+1,y+1,X-1,Y-1,b)
    def outline(self):
        for y,row in enumerate(self.rows):
            for x,c in enumerate(row):
                if c==" " and any(0<=i<self.w and 0<=j<self.h and self.rows[j][i] not in " ."
                        for i,j in [(x-1,y),(x+1,y),(x,y-1),(x,y+1)]):
                    self.dot(x,y,".")
        return self

def goods():
    art={}
    # Fractured yellow-green ore with a dark stone rind.
    t=art['uranium']=Tile()
    for y,row in enumerate((
        "      4443",
        "    45wwvv32",
        "   4wwvvvut32",
        "  35vvuut34ut",
        "  4vut324wwvu2",
        " 32ut154vvvut1",
        " 34432wvuut32",
        " 2wvv3uut142ut",
        "4wvvut3214vvu2",
        "3vuut24wvvvut1",
        "2ut214vvvutt1",
        " 21t3vuut232",
        "   12tt211",
        "     110"
    ),1):
        for x,c in enumerate(row,1):t.dot(x,y,c)
    t=art['antirad']=Tile()
    t.bevel(5,1,10,3,'652').box(6,4,9,4,'p').box(4,5,11,13,'n')
    t.box(3,6,12,12,'p').box(4,6,10,12,'q').box(5,7,11,12,'n').box(4,13,11,14,'m')
    t.box(3,8,12,11,'5').box(4,8,10,11,'7').box(7,7,8,12,'+').box(5,9,10,10,'!')
    t.line(4,6,4,8,'7').dot(6,5,'r').dot(4,13,'q').dot(9,2,'3')
    t=art['counter']=Tile()
    t.line(2,7,2,12,'4').line(2,12,6,14,'3').bevel(1,3,3,8,'652')
    t.bevel(5,2,13,13,'mkf').box(8,1,11,1,'4').box(6,4,12,8,'1').box(7,5,11,7,'7')
    t.dot(11,5,'!').line(9,7,10,5,'0').box(7,10,9,11,'1').dot(11,10,'!').dot(11,11,'+')
    t=art['receiver']=Tile()
    t.line(5,2,5,6,'5').dot(5,1,'!').line(8,4,11,4,'4').bevel(3,5,12,14,'532')
    t.box(4,6,11,10,'n').line(5,9,7,7,'s').line(7,7,10,9,'r').dot(7,9,'!').dot(5,12,'c').box(7,12,10,12,'0')
    t.line(8,3,9,2,'s').dot(10,1,'s').line(11,3,12,2,'q')
    t=art['tainted']=Tile()
    for x,y,r,c in [(7,8,6,'z'),(7,7,5,'y'),(6,7,4,'x'),(10,6,4,'a'),(10,6,3,'y'),(10,6,2,'x')]:t.disk(x,y,r,c)
    t.line(4,5,6,4,'d').line(3,7,5,9,'a').line(9,10,12,7,'v').box(10,10,11,13,'u').dot(10,12,'w').dot(5,7,'v').dot(7,10,'u').dot(7,13,'w')
    t=art['crystal']=Tile()
    t.bevel(4,2,11,13,'642').box(5,1,10,2,'5').box(5,3,6,12,'5')
    for y in (3,11):t.box(3,y,12,y+1,'1').box(4,y,11,y,'6')
    t.box(4,6,11,9,'g').box(5,6,10,9,'m').box(6,7,7,8,'0').line(9,7,9,8,'0').dot(8,8,'0')
    t=art['guidance']=Tile()
    for i in (3,6,9,12):
        t.box(i,1,i,14,'e').box(1,i,14,i,'g')
    t.bevel(2,2,13,13,'rpn').box(4,4,11,11,'0').bevel(5,5,10,10,'432').line(6,9,9,6,'r').dot(6,6,'s').dot(11,3,'m')
    t=art['engine']=Tile()
    t.bevel(5,1,10,4,'542').bevel(3,4,12,7,'653').box(4,5,11,5,'p').box(5,8,10,9,'2')
    for j in range(5):
        w=2+(j+1)//2
        t.box(7-w,9+j,8+w,9+j,'3').dot(8+w,9+j,'1').dot(8-w,9+j,'5')
    t.box(2,13,13,14,'1').box(4,13,11,13,'d').box(6,13,9,13,'7').line(2,5,2,9,'g').line(2,9,4,10,'k')
    t=art['frame']=Tile()
    for y in (2,7):
        t.line(4,y,11,y+5,'4').line(11,y,4,y+5,'5')
    for x in (3,11):t.bevel(x,2,x+1,13,'632')
    for y in (1,7,13):t.bevel(2,y,13,y+1,'654').dot(4,y,'7').dot(11,y,'7')
    t.box(6,7,9,7,'k')
    t=art['warhead']=Tile()
    for y in range(1,14):
        w=min(4,(y-1)//2+1)
        t.box(7-w,y,8+w,y,'b' if y<6 else '4').dot(8-w,y,'d' if y<6 else '6').dot(8+w,y,'a' if y<6 else '2')
    t.box(4,6,11,6,'0').box(3,11,12,12,'k').box(4,13,11,14,'2').box(6,8,9,9,'0').box(7,8,8,8,'!')
    for key,hue,diameter in [('rocket','r',1),('missile','c',1),('icbm','k',2),('mirv','b',2)]:
        t=art[key]=Tile()
        for y in range(1,14):
            w=min(diameter,(y-1)//2)
            if y>=11:w+=(y-10)
            base=hue if y<5 or y==9 else ('6' if key!='icbm' else '3')
            t.box(7-w,y,7+w,y,base).dot(7-w,y,'7' if y>=5 else 'e')
            if w:t.dot(7+w,y,'3' if y>=5 else 'a')
        if key=='rocket':t.disk(7,6,1,'p').dot(7,6,'s')
        if key=='icbm':t.box(5,5,9,5,'0').box(6,6,6,8,'5')
        if key=='mirv':
            for x in (4,7,10):t.box(x-1,4,x+1,6,'4').box(x-1,2,x+1,3,'b').dot(x,1,'c').dot(x-1,2,'d').dot(x,5,'6')
            t.box(5,7,9,7,'1')
        t.box(6,13,8,13,'1').dot(7,14,'d')
        if key in ('rocket','missile'):
            rotated=Tile()
            for y in range(16):
                for x in range(16):
                    i,j=round(7+(x+y-15)*.707),round(7+(y-x)*.707)
                    if 0<=i<16 and 0<=j<16:rotated.dot(x,y,t.rows[j][i])
            art[key]=rotated
        if key=='missile':art[key].line(4,6,8,6,'3').line(9,7,9,11,'3').dot(11,3,'!')
    t=art['hood']=Tile()
    t.bevel(2,4,13,12,'mkf').bevel(4,2,11,4,'emk').box(3,5,12,10,'0').box(4,6,11,9,'p').box(5,6,10,7,'r').line(5,8,7,6,'s')
    t.box(6,10,9,13,'2').box(7,11,8,12,'5')
    for x in [3,10]:t.bevel(x,10,x+2,13,'431').box(x,11,x+1,11,'k')
    t=art['coat']=Tile()
    t.bevel(4,3,11,13,'mkf')
    for x in [1,11]:t.bevel(x,3,x+3,7,'mkf').box(x,6,x+3,6,'6')
    t.box(6,2,9,4,'1').line(7,5,7,12,'g').box(4,10,11,11,'1').box(7,10,8,11,'5').box(8,6,10,8,'2').dot(9,7,'r')
    t=art['pants']=Tile()
    t.bevel(3,2,12,6,'mkf').box(3,2,12,3,'1').box(7,2,8,3,'6')
    for x in (3,9):t.bevel(x,6,x+3,13,'mkf').box(x,9,x+3,10,'3').box(x,12,x+3,12,'6')
    t=art['boots']=Tile()
    for x in (1,9):
        t.bevel(x+1,5,x+4,12,'432').box(x+1,5,x+4,6,'k').box(x+1,8,x+4,8,'6').bevel(x,10,x+4,13,'532').box(x,13,x+4,13,'0')
    return {k:v.outline() for k,v in art.items()}

def hull():
    t=Tile(fill='1').bevel(0,0,15,15,'321').bevel(1,1,14,14,'543')
    for x in [1,14]:
        for y in [1,14]:t.dot(x,y,'0')
    return t

def stripes(t,y):
    for i in range(16):
        for j in (0,1):t.dot(i,y+j,'0' if (i+j)%6<3 else 'k')
    return t

def panels():
    side=hull().bevel(3,3,12,11,'123')
    for y in (4,6,8,10):side.box(4,y,11,y,'0')
    top=hull().disk(7.5,7.5,6.5,'1').disk(7.5,7.5,5.4,'5').disk(7.5,7.5,4.5,'2')
    for i,j in [(5,5),(5,10),(10,5),(10,10)]:top.disk(i,j,1,'0').dot(i,j,'r')
    f=stripes(hull(),13).box(2,2,13,6,'0').box(3,3,9,5,'p').line(4,5,6,3,'r').line(6,3,8,5,'s').box(11,3,12,4,'v')
    f.bevel(2,7,13,12,'321').box(4,8,11,9,'0').box(5,9,10,9,'6').box(6,11,9,11,'m')
    pad=hull().disk(7.5,7.5,6.5,'0').disk(7.5,7.5,5.5,'k').disk(7.5,7.5,4.5,'2')
    pad.box(7,0,8,15,'1').box(0,7,15,8,'1').box(6,6,9,9,'0').box(7,7,8,8,'r')
    edge=stripes(stripes(hull(),0),14)
    edge.box(3,4,12,11,'2')
    for x in (4,7,10):edge.box(x,5,x+1,10,'1').box(x,5,x,10,'0')
    casing=stripes(hull(),1).box(2,5,13,12,'1')
    for x in (3,6,9,12):casing.line(x,6,x,11,'5')
    out=dict(vent=side,rotor=top,control=f,pad_top=pad,deck=edge,skirt=casing)
    for name,base,highlight,dim in [('nozzle','3','5','1'),('body','6','7','4'),('collar','5','6','3'),('nose','b','c','a')]:
        t=Tile(fill=base).box(0,0,1,15,dim).box(14,0,15,15,dim).box(3,0,4,15,highlight)
        t.line(0,0,15,0,dim).line(0,15,15,15,dim)
        if name=='nose':t.box(0,12,15,13,'6')
        if name=='body':t.box(6,2,9,12,'2').box(7,3,8,7,'r').dot(7,10,'k')
        if name=='collar':stripes(t,10).box(6,3,9,7,'2').box(7,4,8,6,'b')
        if name=='nozzle':
            for x in range(1,16,3):t.line(x,1,x,14,'0')
            t.box(0,2,15,3,'5').box(0,11,15,12,'k')
        out[name]=t
    return out

def weather(t):
    worn={'k':'gg','g':'fk','m':'kg','6':'54','5':'43','4':'3e'}
    for y,row in enumerate(t.rows):
        for x,c in enumerate(row):
            n=(x*73^y*151^x*y*37)%19
            if c in worn and n<4:t.dot(x,y,worn[c][n<2])
    return t

def suit(legs):
    # Standard humanoid equipment UV islands, including mirrored limbs.
    a=Tile(64,32)
    for x,w,h in [(0,4,12),(16,8,12),(40,4,12)]:
        a.box(x,20,x+2*w+7,31,'k').box(x+4,16,x+2*w+3,19,'m')
        for i in (x,x+4,x+4+w,x+8+w):a.box(i,20,i,31,'g')
    a.box(0,24,15,25,'6').box(0,27,15,31,'1').box(0,30,15,30,'4')
    a.box(4,26,7,28,'3').box(0,20,15,21,'g')
    a.box(16,28,39,29,'1').box(23,20,23,31,'2').box(23,28,24,29,'5')
    a.box(25,22,27,25,'1').box(25,23,26,23,'r')
    a.box(32,21,38,27,'2').box(33,22,37,26,'4').box(34,22,34,26,'6')
    a.box(40,23,55,24,'6').box(40,28,55,31,'1').box(40,29,55,29,'3')
    if legs:
        a.box(0,26,15,31,'g').box(4,24,7,26,'2').box(0,27,15,27,'6')
        return weather(a)
    a.box(0,8,31,15,'k').box(8,0,23,7,'m').box(0,14,31,15,'g')
    a.box(7,9,16,14,'0').box(8,10,15,13,'p').box(8,10,15,11,'q')
    a.line(8,12,10,10,'s').dot(11,10,'r').box(10,13,13,15,'1').box(11,14,12,14,'4')
    for x in (6,15):a.box(x,13,x+2,15,'2').box(x,14,x+2,14,'6')
    return weather(a)
