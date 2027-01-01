from pathlib import Path
base=Path("build/ashfall")
base.mkdir(parents=True, exist_ok=True)
import moderngl as gl, numpy as np
from PIL import Image,ImageDraw,ImageFont
ctx=gl.create_standalone_context()
source=Path('ashfall/client/resources/assets/ashfallfx/shaders/post/thermal.fsh').read_text()
# Render the full post-process with the eye level with the cap, beyond the terrain view.
def check_depth():
    vertex="""#version 330
    #extension GL_ARB_separate_shader_objects : require
    layout(location=0) out vec2 texCoord;
    void main(){
        texCoord=vec2(gl_VertexID==1?2.:0.,gl_VertexID==2?2.:0.);
        gl_Position=vec4(texCoord*2.-1.,0.,1.);
    }"""
    shader=ctx.program(vertex_shader=vertex,fragment_shader=source)
    size=(448,448)
    target=ctx.simple_framebuffer(size,components=4)
    target.use()
    params=np.zeros(88,dtype='f4')
    params[:16]=params[16:32]=np.eye(4).flatten()
    # Narrow the field of view to resolve the smaller cap at 14,000 blocks.
    params[0]=params[5]=30
    params[16]=params[21]=1/30
    scale=.8+8.2*64/184
    params[32:36]=(0,-260,-14000,51*(1+.5*scale))
    params[47]=1
    params[48:52]=(1,72,2,384)
    params[56]=3.6
    params[60]=scale
    params[64]=8192
    ubo=ctx.buffer(params)
    shader["Ashfall"].binding=1
    ubo.bind_to_uniform_block(1)
    if "SamplerInfo" in shader:ctx.buffer(reserve=32).bind_to_uniform_block(0)
    for i,name in enumerate(("SceneSampler","DepthSampler","AshfallHorizonSampler")):
        shader[name].value=i
    ctx.texture((1,1),3,bytes([166,181,196])).use(0)
    depth=ctx.texture((1,1),1,dtype="f4")
    depth.use(1)
    horizon=ctx.texture((1,1),1,dtype="f4")
    horizon.use(2)
    quad=ctx.vertex_array(shader,[])
    def frame(z,dh,age):
        params[35]=age*(1+.5*scale)
        params[68:84]=np.eye(4).flatten()
        params[84]=1 if dh else 0
        ubo.write(params)
        depth.write(np.array([z],dtype="f4"))
        horizon.write(np.array([.5],dtype="f4"))
        quad.render(vertices=3)
        return np.frombuffer(target.read(components=3),np.uint8).reshape(448,448,3).astype(int)
    clear=frame(0,False,136)
    sky=frame(0,False,51)
    change=np.max(abs(sky-clear),axis=2)
    assert (change>20).sum()>2500 and change[224,224]>20
    for z,dh in ((.01,False),(0,True)):
        assert np.max(abs(frame(z,dh,51)-clear))<=1
    print("Distant sky, foreground depth, DH depth and expiration passed")
    # Uniform open ground, 220 blocks below the camera. Nothing casts a shadow.
    # Reverse Z with a 1-block near plane, camera looking down -Z.
    proj=np.array([[1,0,0,0],[0,1,0,0],[0,0,0,1],[0,0,-1,0]],dtype='f4')
    params[:16]=proj.T.flatten()
    params[16:32]=params[68:84]=np.linalg.inv(proj).T.flatten()
    params[32:36]=(0,4,-856,2.5)
    params[44]=1
    params[48:52]=(1,72,1,320)
    params[52]=512+224+3
    params[60]=5.925
    params[67]=3
    params[84]=1
    ubo.write(params)
    ctx.texture((1,1),3,bytes([86,90,50])).use(0)
    z=np.maximum(0,1-(np.arange(448)+.5)/224)/220
    plane=ctx.texture((1,448),1,z.astype('f4').tobytes(),dtype='f4')
    depth.write(np.zeros(1,dtype='f4'))
    plane.use(2)
    quad.render(vertices=3)
    photo=np.frombuffer(target.read(components=3),np.uint8).reshape(448,448,3).astype(int)
    # Include the projected depth crossing, outside the actual fireball.
    step=abs(np.diff(photo[95:181,80:368],axis=0)).max()
    assert step<=10, ('flat-ground discontinuity',step)
    assert photo[132,224,0]>150 and photo[224,224,0]>235
    # Simulate a DH tile whose colour is present but depth has ended.
    horizon_cut=np.broadcast_to(z[:,None],(448,448)).copy()
    horizon_cut[:,310:]=0
    half=ctx.texture((448,448),1,horizon_cut.astype('f4').tobytes(),dtype='f4')
    half.use(2)
    quad.render(vertices=3)
    split=np.frombuffer(target.read(components=3),np.uint8).reshape(448,448,3).astype(int)
    seam=abs(split[115:168,309]-split[115:168,310]).max()
    assert seam<=8, ('DH coverage discontinuity',seam)
    print('Airburst lighting passed, flat-ground step',step,'DH seam',seam)
check_depth()

frag="""#version 330
out vec4 color;
uniform float unit, t, middle;
uniform vec2 dim;
const vec4 settings=vec4(1.,72.,0.,0.);
"""+source[source.index('float sat('):source.index('vec3 positionAt')]+source[source.index('float cloudStage('):source.index('void main()')]+"""
void main(){
 vec2 xy=vec2(gl_FragCoord.x-middle,gl_FragCoord.y)/unit;
 vec3 ray=vec3(0.,0.,1.);
 vec3 c=vec3(-xy,180.*cloudZoom(t));
 float j=hash(vec3(gl_FragCoord.xy,2.3));
 vec4 cloud=volume(ray,c,t,1000.,j,0.,3.6,0.);
 float k=gl_FragCoord.y/dim.y;
 vec3 sky=mix(vec3(.96,.882,.767),vec3(.325,.51,.706),pow(k,.72));
 vec3 linear=sky*sky*(1.-cloud.a)+cloud.rgb;
 float x=abs(xy.x),y=xy.y;
 float skirt=exp(-length(vec2(x/80.,y/13.)));
 float shaft=exp(-length(vec2(x/27.,(y-12.)/48.)));
 float core=exp(-length(vec2(x/13.,y/9.)));
 vec3 tint=mix(vec3(1.,.29,.065),vec3(1.,.81,.52),exp(-t*.95));
 linear+=smoothstep(.0,.22,min(gl_FragCoord.x/dim.x,1.-gl_FragCoord.x/dim.x))*baseHeat(t<=7.?t:t*3.)*(tint*(3.2*skirt+1.65*shaft)*(1.-.52*cloud.a)+vec3(1.,.68,.32)*core*6.);
 vec3 bright=max(linear-.58,vec3(0));
 vec3 rgb=sqrt(min(linear,vec3(.58))+.42*(1.-exp(-bright*2.38)));
 float xfrac=gl_FragCoord.x/dim.x;
 float fade=smoothstep(.0,.17,min(xfrac,1.-xfrac));
 float keep=mix(1.,fade,1.-smoothstep(7.,27.,y));
 vec3 skyColor=sqrt(min(sky*sky,vec3(.58))+.42*(1.-exp(-max(vec3(0),sky*sky-.58)*2.38)));
 color=vec4(mix(skyColor,rgb,keep),cloud.a);
}"""
vs="""#version 330
void main(){gl_Position=vec4(gl_VertexID==1?3.:-1.,gl_VertexID==2?3.:-1.,0.,1.);}"""
prog=ctx.program(vertex_shader=vs,fragment_shader=frag)
vao=ctx.vertex_array(prog,[])
def font(n,b=True):
 try: return ImageFont.truetype("segoeuib.ttf" if b else "segoeui.ttf",n)
 except OSError: return ImageFont.truetype("DejaVuSans-Bold.ttf" if b else "DejaVuSans.ttf",n)
def sheet(tag,stage,values,limits,widths,tick,kind):
 ss=2; H=940; pad=148; top=182; foot=162
 W=sum(widths)+pad+48
 navy='#101e2b'; orange='#ffba58'; dim='#bbcedb'
 img=Image.new('RGB',(W,top+H+foot),navy)
 pen=ImageDraw.Draw(img)
 pen.text((56,42),'DOOMSDAY FOUNDRY     /     CLOUD PROFILES',fill=orange,font=font(26),anchor='lm')
 pen.text((52,112),kind,fill='white',font=font(62),anchor='lm')
 pen.text((W-54,51),'SIDE VIEW     /     SURFACE BURST     /     HEIGHT IN BLOCKS',fill=dim,font=font(25),anchor='rm')
 pen.text((W-54,112),'Same growth stage  \u2022  Time since detonation shown below',fill='white',font=font(28,False),anchor='rm')
 ppm=H/limits
 prog['t'].value=stage
 previous=0
 start=pad
 for n,width in zip(values,widths):
  scale=.8+8.2*n/(120+n)
  dimen=(width*ss,H*ss)
  fbo=ctx.simple_framebuffer(dimen,components=4);fbo.use()
  u=min(1,max(0,(stage-2)/14))
  zoom=1+.25*u*u*(3-2*u)
  middle=width*.5-ppm*scale*zoom*(min(stage,12)*.56+.28*max(stage-12,0))
  prog['unit'].value=ppm*scale*ss
  prog['middle'].value=middle*ss
  prog['dim'].value=dimen
  vao.render(vertices=3)
  a=np.frombuffer(fbo.read(components=4),np.uint8).reshape(dimen[1],dimen[0],4)[::-1]
  alpha=a[:,:,3]
  occupied=np.where((alpha>38).sum(axis=1)>ss*ppm*scale*zoom*1.6)[0]
  h=(H-occupied.min()/ss)/ppm
  assert previous<h<limits, (n,h)
  if n==64 and stage==17: assert abs(h-350)<7,h
  previous=h
  print(n,round(h),int(alpha[:,0].max()),int(alpha[:,-1].max()))
  # Fuse the illuminated dust along the baseline into a continuous horizon.
  tile=Image.fromarray(a[:,:,:3]).resize((width,H),Image.Resampling.LANCZOS)
  img.paste(tile,(start,top))
  mid=start+width//2
  pen.text((mid,top+H+48),f'{n} kg',font=font(35),fill='white',anchor='mm')
  pen.text((mid,top+H+90),f'~{round(h):,} blocks',font=font(25),fill=orange,anchor='mm')
  pen.text((mid,top+H+129),f'{(stage if stage<=7 else 3*stage)*(1+.5*scale):.1f} s',font=font(24,False),fill=dim,anchor='mm')
  start+=width
  fbo.release()
 g=ImageDraw.Draw(img,'RGBA')
 for v in range(0,limits+1,tick):
  y=top+H-round(v*ppm)
  g.line((pad-15,y,pad-1,y),fill=dim,width=2)
  g.text((pad-28,y),f"{v:,}",font=font(26),fill=dim,anchor='rm')
  if v:g.line((pad,y,start-1,y),fill=(250,251,255,67),width=2)

 g.line((pad,top+H,start-1,top+H),fill=orange,width=3)
 img.save(base/(tag+'.png'));img.resize((1180,int(1180*img.height/W)),Image.Resampling.LANCZOS).save(base/(tag+'-preview.png'))
for tag,t,limit,kind in [('Mature31',17,650,'Mature mushroom clouds'),('Rising31',5.8,520,'Rising mushroom clouds')]:
 sheet(tag,t,[1,3,20,48,64,144,200],limit,[220,240,335,460,535,770,850],100 if t==17 else 50,kind)
sheet('Small31',17,[1,3,10,20],230,[435,485,665,865],25,'Smaller payloads')
