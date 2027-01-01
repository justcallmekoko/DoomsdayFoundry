#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D SceneSampler;
uniform sampler2D DepthSampler;
uniform sampler2D AshfallHorizonSampler;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 SceneSize;
    vec2 HorizonSize;
    vec2 DepthSize;
};
layout(std140) uniform Ashfall {
    mat4 vp;
    mat4 inverseVP;
    vec4 burst[3];
    vec4 visibility;
    vec4 settings;
    vec4 altitude;
    vec4 phase;
    vec4 sizes;
    vec4 terrain;
    mat4 horizonInverse;
    vec4 horizon;
};

float sat(float x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
float hash(vec3 p){
    p=fract(p*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yxz+33.33);
    return fract((p.x+p.y)*p.z);
}
float noise3(vec3 p){
    vec3 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    vec3 a=vec3(1,0,0),b=a.yxz,c=a.zyx;
    return mix(mix(mix(hash(i),hash(i+a),f.x),mix(hash(i+b),hash(i+b+a),f.x),f.y),
               mix(mix(hash(i+c),hash(i+c+a),f.x),mix(hash(i+c+b),hash(i+c+b+a),f.x),f.y),f.z);
}
float turbulence(vec3 p){
    const mat3 rot=mat3(.0,.8,.6,-.8,.36,-.48,-.6,-.48,.64);
    float n=noise3(p)*.55;
    p=rot*p*2.12+9.4;
    n+=noise3(p)*.27;
    p=rot*p*2.07-5.;
    return n+noise3(p)*.13+noise3(rot*p*2.1)*.05;
}
vec3 positionAt(vec2 uv,float depth){
    float z=1.-settings.z*(1.-depth);
    vec4 p=inverseVP*vec4(uv*2.-1.,z,1.);
    return p.xyz/max(1.e-7,p.w);
}
// Vanilla wins in the overlap. DH has a different near plane and may use
// either depth direction. Reconstruct distance with its own frame transform.
float distantDistance(vec2 uv){
    if(horizon.x==0.)return 0.;
    float z=textureLod(AshfallHorizonSampler,uv,0.).r;
    if(abs(z-horizon.y)<.0000001)return 0.;
    vec4 h=horizonInverse*vec4(uv*2.-1.,1.-horizon.x*(1.-z),1.);
    float d=length(h.xyz)/max(abs(h.w),1.e-7);
    return d>0. && d<65536.?d:0.;
}
float surfaceDistance(vec2 uv){
    float depth=textureLod(DepthSampler,uv,0.).r;
    return depth>.000001?length(positionAt(uv,depth)):distantDistance(uv);
}
// Approximate broad ridges in the depth buffers while the server resolves actual cover.
// Require sustained height above the path so a single treetop cannot shelter a valley.
float scorchExposure(vec3 ground,vec3 center){
    vec2 path=center.xz-ground.xz;
    float span=length(path);
    if(span<24.)return 1.;
    vec2 axis=path/span;
    float last=0.,prior=0.,cover=0.;
    int steps=int(min(25.,floor(span/4.)));
    for(int j=1;j<steps;j++){
        vec3 p=mix(ground,center,float(j)/float(steps));
        vec4 clip=vp*vec4(p,1.);
        if(clip.w<=0.)break;
        vec2 uv=clip.xy/clip.w*.5+.5;
        if(any(greaterThan(abs(uv-.5),vec2(.5))))break;
        float depth=surfaceDistance(uv);
        vec3 ob=normalize(p)*depth;
        vec2 delta=ob.xz-ground.xz;
        float along=dot(delta,axis);
        float ridge=0.;
        if(depth>0. && along>4. && along<span-8. && length(delta-axis*along)<32.){
            float height=ob.y-mix(ground.y,center.y,along/span);
            ridge=smoothstep(10.,17.,height);
        }
        cover=max(cover,min(prior,min(last,ridge)));
        prior=last;
        last=ridge;
        if(cover>=1.)break;
    }
    return 1.-cover;
}
// Walk toward the light in world space. Occluders outside the camera cannot be recovered from depth.
float transmission(vec3 pos,vec3 light,float jitter){
    float result=1.;
    for(int i=0;i<16;i++){
        float u=(float(i)+.5+jitter)*.057;
        vec3 p=mix(pos,light,u);
        vec4 clip=vp*vec4(p,1.);
        if(clip.w<=0.)break;
        vec2 uv=clip.xy/clip.w*.5+.5;
        if(any(greaterThan(abs(uv-.5),vec2(.5))))break;
        float obstacle=surfaceDistance(uv);
        if(obstacle<=0.)continue;
        float gap=length(p)-obstacle;
        // A continuous foreground slope can sit far in front of the light.
        // Ignore unrelated near silhouettes crossing a more distant ray.
        float bias=max(.24,obstacle*.0015);
        bool ridge=horizon.x>0. && obstacle>=min(length(pos),length(light))-.02*length(pos);
        if(gap>bias&&(ridge||gap<12.+u*25.))result=min(result,.08+.25*u);
    }
    return result;
}
// Trace the first 64 blocks toward a distant light. Sampling a fraction of
// the full distance would step over entire groves on the first sample.
float flashShadow(vec3 pos,vec3 dir){
    float pass=1.;
    for(int k=1;k<=32;k++){
        float u=float(k)/32.;
        float travel=8.*u+56.*u*u;
        vec3 p=pos+dir*travel;
        vec4 clip=vp*vec4(p,1.);
        if(clip.w<=0.)break;
        vec2 at=clip.xy/clip.w*.5+.5;
        if(any(greaterThan(abs(at-.5),vec2(.5))))break;
        float hit=surfaceDistance(at);
        if(hit<=0.)continue;
        float gap=length(p)-hit;
        float bias=.12+.0015*length(pos);
        if(gap>bias && gap<16.+travel*.35){
            float mask=smoothstep(bias,bias+.6+travel*.025,gap);
            pass=min(pass,1.-mask*(1.-smoothstep(36.,64.,travel)));
            if(pass<.02)break;
        }
    }
    return pass;
}
// Art direction: the 64 kg reference silhouette was 280 blocks at stage 17.
// Grow out of the original ignition volume without rescaling the flash or ground wave.
// Keep ignition and the pre-ash cap on the original clock. Then slow the rise and drift.
float cloudStage(float t){
    if(t<=7.)return t;
    return t<51.?7.+(t-7.)*(10./44.):t/3.;
}
float cloudZoom(float stage){return mix(1.,1.25,smoothstep(2.,16.,stage));}
// Local thermal field shared by direct flame and scattered light.
float heat(float n,float head,float radius,float ball,float t){
    t-=.49*max(0.,t-1.5); // Slower cooling after the initial luminous pulse.
    float temp=(1.-smoothstep(-1.,1.5,ball+(n-.49)*radius*.89))*exp(-t*.46);
    temp+=sat(.82-n)*exp(-t*.26)*smoothstep(-radius*.9,0.,head);
    return sat((temp*1.29+(.48-n)*1.4*smoothstep(0.,.095,temp))*(1.-smoothstep(1.,9.,t)));
}
float powerOfFire(float hot){return hot*hot*(1.+1.6*pow(hot,5.));}
// Fine incandescent dust at the foot outlives the opening pulse.
float baseHeat(float t){return (1.-smoothstep(2.4,15.,t))*(.56+.44*exp(-t*.5));}
// Advected smoke volume. The cap rolls around a horizontal vortex, drawing a ragged column behind it.
vec4 medium(vec3 q,float t,float h,float radius,float fire,float ground,float seed){
    float head=q.y-h;
    float r=length(q.xz);
    float cap=length(vec2(r,head*1.68))-radius*.92;
    float lobes=noise3(vec3(q.xz*.145,head*.12-t*.3+seed));
    float rim=length(vec2(r-radius*.67,head+radius*(.22-lobes*.3)))-radius*(.27+.27*lobes);
    float stemR=radius*(.185+.25*sq(sat(q.y/h))+.13*exp(-abs(q.y)*.32));
    float stem=max(r-stemR,max(q.y-h,-q.y-1.-(ground>40.?0.:min(ground,30.))));
    float ball=length(q-vec3(0,h*.77,0))-fire;
    float foot=length(vec2(r,3.5*(q.y+ground)))-min(t*11.,34.);
    float base=min(min(cap,rim),min(stem,ball));
    if(base>radius*.48+2.&&foot>15.)return vec4(0);
    vec3 flow=q;
    flow.y-=h+t*1.25;
    float roll=exp(-abs(head)*.10);
    flow.xz+=q.xz/max(.1,r)*roll*(head*.29+sin(t*.9)*1.3);
    flow.y+=roll*(r-radius*.5)*.8;
    flow+=vec3(seed,seed*.47,-seed*.83);
    vec3 curl=vec3(noise3(flow*.11),noise3(flow*.137+8.4),noise3(flow*.127-6.4))-.5;
    flow+=curl*3.6;
    float n=turbulence(flow*.206+vec3(9.5,1.7,2.6));
    float turbulenceOffset=(n-.49)*radius*.89;
    float d=base+turbulenceOffset;
    float smoke=(1.-smoothstep(-1.8,1.25,d))*mix(.15,.65,n);
    smoke*=1.-.90*smoothstep(12.,35.,t)*(1.-smoothstep(-h*.65,-h*.25,head));
    float dirt=turbulence(vec3(q.x,q.y+ground-t*.35,q.z)*.28);
    float dust=(1.-smoothstep(-1.,2.,foot+26.*(dirt-.5)))*.32*smoothstep(.18,1.,t)*exp(-t*.18)*(1.-smoothstep(23.,40.,ground));
    float hot=heat(n,head,radius,ball,t);
    float light=sat(.43+.47*head/radius+.27*(q.x*.6-q.z*.8)/radius+(n-.5)*.9);
    float shadowTap=turbulence(flow*.206+vec3(9.8,2.2,2.35));
    light=sat(light+.9*(shadowTap-n)-.1);
    vec3 ash=mix(vec3(.012,.011,.016),vec3(.54,.49,.43),light*light);
    ash=mix(ash,vec3(.145,.099,.072)*(.35+dirt),sat(dust*4.));
    vec3 ember=vec3(4.3,.48,.017)*hot*hot+vec3(5.,4.,1.4)*pow(hot,7.);
    // Scatter emission into cooler smoke using the local and nearby advected fire field.
    // The same cooling mask extinguishes both direct and indirect light.
    if(t<16.3 && smoke>0. && abs(head)<radius*1.3){
        float opposite=turbulence(flow*.206+vec3(9.2,1.2,2.85));
        float energy=.30*powerOfFire(hot)+.35*powerOfFire(heat(shadowTap,head,radius,ball,t))
                    +.35*powerOfFire(heat(opposite,head,radius,ball,t));
        float envelope=1.-smoothstep(.45,1.3,abs(head)/radius);
        ash+=vec3(1.,.196,.036)*envelope*(1.-exp(-energy*5.))*mix(.12,1.12,settings.x);
    }
    float upLight=baseHeat(t)*exp(-abs(q.y+ground*.45)*.054-r*.041);
    ash+=vec3(1.,.28,.046)*upLight*(1.7+3.8*sat(.8-n))*mix(.05,1.,settings.x);
    return vec4(ash+ember*smoothstep(0.,.08,smoke),smoke+dust);
}
vec4 volume(vec3 rd,vec3 center,float t,float limit,float jitter,float ground,float seed,float localDepth){
    float h=1.+58.*(1.-exp(-max(0.,t-.45)*.24));
    // Gradual widening after the initial rise. Drift slows as the cap disperses.
    float mature=smoothstep(9.,40.,t);
    float radius=2.+23.*(1.-exp(-t*.58))+8.*mature;
    float drift=.56*min(t,12.)+.28*max(t-12.,0.);
    float fire=(2.+15.*(1.-exp(-t*3.)))*(1.-smoothstep(1.85,5.35,t));
    // Work in plume units. A sky ray has no terrain far plane, even beyond DH.
    float zoom=cloudZoom(t);
    center/=zoom;
    limit/=zoom;
    ground/=zoom;
    vec3 mid=center+vec3(0,h*.5,0);
    float extent=max(fire+6.,max(radius*1.42,h*.5+max(radius*.95,min(ground+21.,45.))));
    float b=dot(rd,mid),disc=b*b-dot(mid,mid)+extent*extent;
    if(disc<=0.)return vec4(0);
    float start=max(0.,b-sqrt(disc)),end=b+sqrt(disc);
    if(localDepth>=1.)end=min(end,limit);
    if(end<=start)return vec4(0);
    // Cull segments wholly above or below the plume before the expensive noise loop.
    float low=-min(ground+12.,42.);
    float high=h+radius*1.3+fire+3.;
    if(abs(rd.y)>.00001){
        vec2 bounds=(vec2(low,high)+center.y)/rd.y;
        start=max(start,min(bounds.x,bounds.y));
        end=min(end,max(bounds.x,bounds.y));
        if(end<=start)return vec4(0);
    }
    float stride=(end-start)/settings.y;
    jitter=mix(.5,jitter,.6);
    vec4 acc=vec4(0);
    for(int i=0;i<72;i++){
        if(float(i)>=settings.y||acc.a>.993)break;
        float along=start+(float(i)+jitter)*stride;
        float unblocked=1.-localDepth*smoothstep(limit-.5*stride,limit+.5*stride,along);
        if(unblocked<=0.)break;
        vec3 q=rd*along-center;
        q.x-=drift*smoothstep(0.,40.,q.y);
        // Keep the lower stem and dust anchored near the impact as the cap spreads.
        float baseWeight=1.-smoothstep(0.,max(1.,h*.55),q.y);
        float taper=mix(1.,min(zoom,2.6),baseWeight*baseWeight);
        q.xz*=taper;
        vec4 s=medium(q,t,h,radius,fire,ground,seed);
        float alpha=(1.-exp(-s.a*stride*taper*unblocked))*(1.-acc.a);
        acc+=vec4(s.rgb,1.)*alpha;
    }
    return acc*(1.-smoothstep(21.,45.,t));
}
void main(){
    vec2 uv=texCoord;
    // A short, damped camera jolt. Sample depth and colour at the same offset.
    for(int i=0;i<3;i++){
        if(float(i)>=visibility.w)break;
        if(mod(altitude[i],2048.)<65.||mod(altitude[i],2048.)>67.)continue;
        float age=burst[i].w;
        float motion=settings.x*exp(-age*.78)/(1.+length(burst[i].xyz)/380.);
        uv+=motion*vec2(.006*(sin(age*43.)+.35*sin(age*77.)),.011*sin(age*55.));
    }
    uv=clamp(uv,vec2(.0001),vec2(.9999));
    float depth=texture(DepthSampler,uv).r;
    vec3 pos=positionAt(uv,max(depth,.000001));
    vec3 rd=normalize(pos);
    bool local=depth>.000001;
    float farHit=local?0.:distantDistance(uv);
    bool hit=local||farHit>0.;
    if(farHit>0.)pos=rd*farHit;
    float limit=hit?length(pos):10000.;
    float viewRadius=max(32.,settings.w);
    float localDepth=horizon.x>0.?(hit?1.:0.):
        (local?1.-smoothstep(.62,.91,length(pos.xz)/viewRadius):0.);
    vec3 normal=normalize(cross(dFdx(pos),dFdy(pos))+vec3(0.000001));
    if(dot(normal,rd)>0.)normal=-normal;
    float j=hash(vec3(gl_FragCoord.xy,3.47));
    vec3 scene=texture(SceneSampler,uv).rgb;
    vec3 groundColor=scene*scene;
    // Filter daylight before adding the burst. The sky deck drifts east with ash.
    if(sizes.w>0.){
        float lightness=dot(scene,vec3(.24,.65,.11));
        float amount=sizes.w*smoothstep(.045,.41,lightness);
        groundColor=mix(groundColor,vec3(dot(groundColor,vec3(.24,.65,.11))),amount*.43);
        groundColor*=mix(vec3(1.),vec3(.32,.37,.42),amount);
        if(!hit && rd.y>0.){
            vec2 sky=rd.xz/max(.095,rd.y)*1.45-vec2(phase.w*.025,0.);
            float billows=turbulence(vec3(sky,phase.w*.003));
            vec3 grey=mix(vec3(.058,.066,.078),vec3(.30,.31,.32),smoothstep(.18,.84,billows));
            groundColor=mix(groundColor,grey,amount*.94*smoothstep(.01,.16,rd.y));
        }
    }
    if(visibility.w<.5){fragColor=vec4(sqrt(groundColor),1.);return;}
    vec3 rgb=groundColor;
    // Only the surroundings adapt. Carry the original emission and glare
    // through the pass independently of surface shading.
    vec3 emission=vec3(0);
    float halo=0.;
    float glare=0.;
    for(int i=0;i<3;i++){
        if(float(i)>=visibility.w)break;
        float scale=sizes[i];
        float slow=1.+.5*scale;
        float seconds=burst[i].w;
        float t=seconds/slow;
        // Wave propagation stays on real game seconds, independent of cloud development.
        float front=seconds*40.;
        float pulse=(1.-smoothstep(.24,1.38,seconds/sqrt(slow)))*visibility[i];
        vec3 center=burst[i].xyz;
        float dist=max(.01,length(center));
        vec3 light=center+scale*vec3(0,1.+min(10.,t*5.),0);
        float underground=mod(altitude[i],2048.);
        if(underground==65.){
            float glarePath=visibility[i]*smoothstep(dist-6.,dist+2.,limit);
            float aim=max(0.,dot(rd,center/dist));
            float glow=exp(-seconds*1.25)*settings.x;
            vec3 lit=vec3(1.,.39,.095)*glow*(glarePath*pow(aim,18.)*9.
                +float(hit)*visibility[i]*exp(-length(pos-center)/28.)*2.);
            emission+=lit;
            rgb+=lit;
            continue;
        }
        if(underground==66.){
            // Rising grit without the surface fireball or a high mushroom cap.
            float unit=scale*.32;
            float age=seconds*.63;
            vec4 dust=volume(rd,center/unit,age,limit/unit,j,0.,phase[i],hit?1.:0.);
            float plume=1.-smoothstep(23.,44.,seconds);
            float grit=turbulence(rd*21.+vec3(0.,-seconds*.6,age*.17));
            vec3 soot=vec3(.20,.127,.076)*(.24+1.22*grit+.5*rd.y);
            float scatter=exp(-seconds*.64)*settings.x*visibility[i];
            vec3 fire=vec3(1.,.41,.11)*scatter*(1.4*dust.a+pow(max(0.,dot(rd,center/dist)),180.)*.9);
            rgb=mix(rgb,soot,dust.a*plume*.94)+fire;
            emission=emission*(1.-dust.a*plume)+fire;
            continue;
        }
        float range=length(pos-light)/scale;
        float heatBase=baseHeat(t);
        float peak=6.*exp(-t*2.5)+2.*exp(-t*.57)+pulse*7.+settings.x*heatBase*5.;
        float reach=1./(1.+pow(dist/(350.*scale),1.42));
        float facing=max(0.,dot(rd,center/dist));
        // The projected atmosphere is continuous across both terrain renderers.
        // Estimate the length of the view through haze from its depression below
        // the burst. Keep it independent of depth where the main buffer ends.
        float depression=max(0.,center.y/dist-rd.y);
        float haze=1.-.89*smoothstep(.035,.59,depression);
        float depthGap=(limit-dist*facing)/scale;
        // The visible source and its reflection in the air have different
        // paths. Only the source ends abruptly at a foreground depth hit.
        float air=visibility[i]*haze*smoothstep(.01,.42,facing);
        // A close silhouette has little illuminated air between it and
        // the camera. Keep the short path dark during eye adaptation.
        float column=smoothstep(70.,155.,dist/scale)*smoothstep(25.,180.,limit);
        // Keep the direct sightline depth-tested even for distant ridges.
        // Only off-axis glare can spill across the foreground.
        float airPath=air*column*smoothstep(.05,.20,length(cross(rd,center/dist)));
        // Bloom belongs to the air in front of a surface. Only a ray close
        // to the source needs the hard depth test used by the visible core.
        float miss=length(cross(rd,center/dist))*dist/scale;
        float pathWidth=max(4.,miss*1.6);
        float through=smoothstep(-pathWidth,.12*pathWidth,depthGap);
        float atmosphere=column*smoothstep(3.,18.,miss);
        float luminousPath=mix(through,1.,atmosphere);
        float diff=abs(length(pos-center)-front);
        float wave=(1.-smoothstep(.2,2.8,diff))*exp(-t*.6)*mix(.1,1.,settings.x);
        // The terrain mesh can arrive well after impact. Trace a short-lived
        // surface front from the same origin, speed and radius as the server.
        // A distant mesh without vanilla depth uses the burst ground plane.
        float extra=max(0.,scale-1.);
        float encoded=mod(underground,512.);
        float burstHeight=encoded==67.?0.:(encoded>67.?encoded-3.:encoded);
        bool elevated=underground>=512.;
        bool extreme=underground>=1024.;
        float scar=floor(altitude[i]/2048.);
        if(scar==0.&&!elevated)scar=floor(extra*(31.+9.*extra)+.5); // older server
        float plane=center.y-burstHeight;
        if(scar>1. && (horizon.x>0.?hit:(rd.y<-.001 && plane<0.))){
            float groundDist=plane/min(-.001,rd.y);
            vec3 ground=rd*mix(groundDist,limit,localDepth);
            vec3 rel=ground-center;
            float d=length(rel);
            if(d<scar+24. && d<front+28.){
                float rough=noise3(vec3(rel.xz*.055,phase[i]));
                float grain=noise3(vec3(rel.xz*.31,phase[i]));
                float delta=front-d+9.*(rough-.5);
                float edge=1.-smoothstep(scar*.93,scar+2.,d+12.*(rough-.5));
                float dry=1.-smoothstep(.015,.13,scene.b-max(scene.r,scene.g));
                float mask=edge*dry*(horizon.x>0.?1.:smoothstep(.015,.09,-rd.y));
                float age=max(0.,delta*.025);
                float behind=smoothstep(-1.,5.,delta);
                // Release the temporary surface only behind the completed server sweep.
                float delay=farHit>0.?64.:0.;
                float pending=smoothstep(terrain[i]-32.-2.*delay,terrain[i]-delay,length(rel.xz));
                float hold=max(pending,1.-smoothstep(12.*slow,35.*slow,age));
                if(hit && mask*hold>.001)mask*=scorchExposure(ground,center);
                float shade=dot(scene,vec3(.26,.62,.12));
                vec3 charColor=mix(vec3(.022,.017,.016),vec3(.18,.11,.058),
                    sat(.42*d/scar+.35*rough+.22*grain));
                charColor*=.32+1.6*shade;
                float charMask=mask*behind*hold*(1.-.7*localDepth*(1.-pending));
                // Change only the unlit ground. Preserve glare, cloud light and overlapping bursts.
                vec3 burned=mix(groundColor,charColor+.09*groundColor,charMask);
                rgb+=burned-groundColor;
                groundColor=burned;
                float dust=exp(-abs(delta-6.)/(4.+14.*rough));
                float sparks=smoothstep(.74,.89,grain)*smoothstep(.42,.76,rough);
                float flicker=.6+.4*sin(seconds*11.+grain*171.);
                vec3 hotFront=vec3(1.,.43,.105)*dust*(.38+rough);
                hotFront+=vec3(2.2,.43,.035)*behind*sparks*flicker*exp(-age*.085);
                rgb+=mask*hotFront*mix(.08,1.,settings.x);
            }
        }
        // The flash acts like a low, broad sun. Use the same pulse on both
        // terrain renderers and taper only the depth-dependent shadow detail.
        // DH can draw colour beyond its depth coverage. Estimate only the
        // diffuse light there. Never use this plane for occlusion or damage.
        float fill=(!hit&&horizon.x>0.&&plane<0.)?smoothstep(.025,.13,-rd.y):0.;
        vec3 receiver=fill>0.?rd*(plane/rd.y):pos;
        if(fill>0.)range=length(receiver-light)/scale;
        float flash=settings.x*pulse*(1.-smoothstep(1050.,1750.,dist/scale));
        if(flash>0.){
            vec3 dir=normalize(light-pos+vec3(0.,dist*.14,0.));
            float shade=1.;
            if(localDepth>0.){
                float sunPass=flashShadow(pos+normal*.19,dir);
                if(horizon.x>0.&&length(light-pos)>64.)sunPass*=transmission(pos+normal*.19,light,j);
                float diffuse=smoothstep(-.18,.22,dot(normal,dir));
                shade=mix(1.,.14+.86*sunPass*(.30+.70*diffuse),localDepth);
            }
            float surface=horizon.x>0.?max(localDepth,fill):max(localDepth,smoothstep(-.025,.10,-rd.y));
            vec3 gain=mix(vec3(.55,.46,.32),vec3(19.,17.,4.6),altitude.w);
            vec3 albedo=min(scene*scene,vec3(.075));
            vec3 bounce=vec3(.009,.008,.005)*altitude.w;
            rgb+=flash*surface*shade*(albedo*gain+bounce);
            rgb+=flash*(1.-surface)*altitude.w*vec3(.23,.37,.67)*(.55+.45*facing);
        }
        if(range<420.&&t<15.&&max(localDepth,fill)>0.){
            vec3 face=fill>0.?vec3(0,1,0):normal;
            float lambert=max(0.,dot(face,normalize(light-receiver)));
            float shadow=fill>0.?1.:transmission(pos+normal*.13,light,j);
            float intensity=peak*shadow*(.06+lambert)/(1.+sq(range/65.));
            intensity*=1.-smoothstep(310.,420.,range);
            vec3 warm=mix(vec3(1.,.31,.07),vec3(1.,.86,.63),exp(-3.*t));
            rgb+=max(localDepth,fill)*warm*intensity*(.08+scene)*mix(.25,1.,settings.x);
            // A brief, uneven pressure ridge catches the faces of nearby trees.
            float ridge=1.-smoothstep(.4,5.,diff);
            float grit=ridge>0.?noise3(pos*.34+vec3(0.,seconds*2.,0.)):0.;
            rgb+=localDepth*(wave+ridge*(.12+.5*grit)*settings.x)*vec3(.52,.39,.23);
        }
        vec4 clip=vp*vec4(center,1.);
        if(clip.w>.01){
            vec2 delta=uv-clip.xy/clip.w*.5-.5;
            float angle=length(cross(rd,center/dist));
            float band=abs(angle*dist-front);
            if(seconds<3.*scale&&facing>.1){
                float strength=(1.-smoothstep(.3,2.+.6*scale,band))*exp(-seconds*.65/scale)*mix(.1,1.,settings.x);
                strength*=mix(haze,smoothstep(-4.,0.,depthGap),localDepth);
                vec2 refractUV=clamp(uv+delta*strength*.046*settings.x,vec2(0.),vec2(1.));
                vec3 displaced=textureLod(SceneSampler,refractUV,0.).rgb;
                vec3 shift=displaced*displaced-scene*scene;
                rgb+=shift+strength*vec3(.08,.064,.052);
            }
            float aim=exp(-3.6*dot(delta,delta));
            float v=length(uv-.5);
            float radial=exp(-angle/(.13+22.*scale/dist));
            float exposure=(pulse*1.18+visibility[i]*.33*exp(-t*.96))*aim*reach;
            if(horizon.x>0.&&hit)exposure*=max(.85*airPath,luminousPath);
            glare=max(glare,exposure*(.52+.97*radial)*(1.-.88*v));
            float openRay=mix(haze,smoothstep(-26.,0.,depthGap),localDepth);
            if(horizon.x>0.&&hit)openRay=mix(through,haze,atmosphere);
            vec3 flashLight=settings.x*pulse*radial*vec3(2.,1.5,.8)*reach*mix(.06,1.,max(openRay,airPath*.85));
            rgb+=flashLight;
            emission+=flashLight;
            // Use angular distance rather than surface brightness. Sparks
            // and bright terrain should never change the outline of the glow.
            float radius=.13+22.*scale/dist;
            halo=max(halo,visibility[i]*openRay*smoothstep(.01,.42,facing)
                *(1.-smoothstep(radius*.82,radius*1.6,angle))*(1.-smoothstep(3.,10.,t)));
        }
        if(elevated && facing>0. && seconds<20.){
            // Thin condensate shells and two spreading horizontal pressure rings.
            float beam=dot(center,rd);
            vec3 nearest=beam*rd-center;
            float ray=length(nearest);
            float path=smoothstep(beam-12.,beam+12.,limit);
            float ripple=sin(atan(nearest.y,nearest.x)*13.+seconds*1.5);
            float edge=abs(ray-front-ripple*1.2);
            float rim=exp(-edge/(1.6+.012*front))*exp(-seconds*.23);
            float disk=0.;
            for(int k=0;k<2;k++){
                float r=front*(.9-.24*float(k));
                float y=center.y-float(k)*scale*5.;
                float l=y/(abs(rd.y)<.0001?.0001:rd.y);
                float d=length(rd.xz*l-center.xz);
                float waveDist=abs(d-r+sin(d*.037+seconds*2.)*1.7);
                if(l>0.&&l<limit)disk+=exp(-waveDist/(3.+r*.024))*exp(-seconds*.125);
            }
            float energy=settings.x*visibility[i]*smoothstep(.1,1.,seconds);
            rgb+=energy*(rim*path*vec3(.46,.61,.8)+disk*vec3(.53,.64,.78));
            if(extreme){
                float core=exp(-sq(ray/(scale*(5.+14.*(1.-exp(-seconds*2.))))));
                float veil=exp(-ray/(scale*80.))*exp(-seconds*.28);
                vec3 aurora=vec3(.28,.51,1.)*veil+vec3(1.,.72,.39)*core*exp(-seconds*.26)*6.;
                rgb+=path*aurora*settings.x*visibility[i];
                emission+=path*aurora*settings.x*visibility[i];
            }
        }
        if(extreme)continue;
        float stage=cloudStage(t);
        if(stage>=45.)continue;
        vec4 cloud=volume(rd,center/scale,stage,limit/scale,j,elevated?65.:burstHeight/scale,phase[i],hit?1.:0.);
        if(underground==67.){
            float soil=cloud.a*(1.-smoothstep(7.,20.,stage));
            cloud.rgb=mix(cloud.rgb,cloud.rgb*vec3(.86,.57,.32)+vec3(.055,.026,.009)*cloud.a,soil*.78);
        }
        vec3 cloudLight=mix(min(cloud.rgb,vec3(.68)),cloud.rgb,settings.x);
        emission=emission*(1.-cloud.a)+cloudLight;
        rgb=rgb*(1.-cloud.a)+cloudLight;
        // Project a low horizontal veil, a broad rising column and a white-hot core.
        // Preserve near silhouettes and the contrast of the rolling outer cap.
        if(facing>.01&&t<15.){
            vec3 offset=(rd*dot(rd,center)-center)/scale;
            float x=length(offset.xz),y=offset.y;
            float width=1.+dist/(scale*530.);
            float groundOffset=elevated?65.:burstHeight/scale;
            float skirt=exp(-length(vec2(x/80.,(y+groundOffset)/13.))/width);
            skirt*=1.-smoothstep(23.,40.,groundOffset);
            float shaft=exp(-length(vec2(x/27.,(y-12.)/48.))/sqrt(width));
            float core=exp(-length(vec2(x/13.,y/9.)));
            float clear=mix(haze,smoothstep(-42.,-3.,depthGap),localDepth);
            float direct=visibility[i]*(horizon.x>0.&&hit?
                smoothstep(-4.,0.,depthGap):mix(.06,1.,clear));
            float lightGain=heatBase*reach*settings.x*smoothstep(.01,.42,facing);
            float spill=lightGain*direct;
            float shaftLight=lightGain*(horizon.x>0.&&hit?visibility[i]*mix(through,mix(.06,1.,haze),atmosphere):direct);
            vec3 tint=mix(vec3(1.,.29,.065),vec3(1.,.81,.52),exp(-t*.95));
            // A wide layer of illuminated dust extends in front of the
            // source. Fade it over the ray footprint instead of clipping
            // the whole layer at the plane through the white core.
            float span=max(4.,length(offset));
            float veil=smoothstep(-1.25*span,.55*span,depthGap);
            float fraction=mix(veil,1.,.65*smoothstep(20.,95.,span));
            float dustLight=mix(spill,heatBase*reach*air*settings.x*fraction,column);
            vec3 glow=tint*(3.2*skirt*dustLight+1.65*shaft*shaftLight)*(1.-.52*cloud.a);
            glow+=mix(spill,shaftLight,smoothstep(4.,16.,miss))*vec3(1.,.68,.32)*core*6.;
            // Broad amber scatter crosses the detail boundary. Keep the
            // white core, shaft and direct shadows tied to surface depth.
            float scatter=mix(direct,air,column);
            glow+=settings.x*scatter*reach*heatBase*vec3(.26,.105,.025)*exp(-length(cross(rd,center/dist))*2.);
            emission+=glow;
            rgb+=glow;
        }
    }
    float loss=(1.-exp2(-terrain.w*settings.x))*(1.-halo);
    rgb=max(vec3(0),rgb-loss*max(rgb-emission,vec3(0)));
    vec3 bright=max(rgb-.58,vec3(0));
    vec3 outColor=sqrt(min(rgb,vec3(.58))+.42*(1.-exp(-bright*2.38)));
    outColor=mix(outColor,vec3(1.,.985,.91),settings.x*(1.-exp(-2.3*glare)));
    fragColor=vec4(outColor,1.);
}
