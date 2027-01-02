package ashfall;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static net.minecraft.world.item.Items.*;
import static net.minecraft.core.particles.ParticleTypes.*;
import static ashfall.Ashfall.*;
import static ashfall.Workshop.*;

final class Effects {
    // Expiring loading-only tickets. Never wait on terrain generation in the flight loop.
    static final TicketType LOAD=new TicketType(80,TicketType.FLAG_LOADING);
    static boolean ready(ServerLevel w,Point at,long tick,int radius){
        var chunks=w.getChunkSource();
        int cx=at.x()>>4,cz=at.z()>>4;
        if(tick%20==0)chunks.addTicketWithRadius(LOAD,new net.minecraft.world.level.ChunkPos(cx,cz),radius);
        for(int x=cx-radius;x<=cx+radius;x++)for(int z=cz-radius;z<=cz+radius;z++)
            if(chunks.getChunkNow(x,z)==null)return false;
        return true;
    }
    // Gameplay threshold of 1 mSv/h. The detector still reads the tail.
    static final double TRACE=1/(3600*Sickness.MSV_PER_POINT);
    static double hazard(Vec3 pos,long now){
        double r=field(pos,now);
        return r>TRACE?r:0;
    }
    static final Set<Item> meat=Set.of(BEEF,COOKED_BEEF,PORKCHOP,COOKED_PORKCHOP,MUTTON,COOKED_MUTTON,
        CHICKEN,COOKED_CHICKEN,RABBIT,COOKED_RABBIT,COD,COOKED_COD,SALMON,COOKED_SALMON);

    static void particles(ServerLevel w,ParticleOptions type,Vec3 v,int n,double spread,double speed){
        w.sendParticles(type,true,true,v.x,v.y,v.z,n,spread,spread,spread,speed);
    }
    static void terrainProgress(ServerLevel w,Scour scan,long now){
        if(scan.scorch==null||scan.scorch<=1||now<=scan.born)return;
        int done=scan.completedRadius();
        if(done>=scan.scorch)return;
        var c=scan.origin.center();
        // Like the flash cue this is a stationary particle on vanilla clients.
        for(var p:w.players())if(p.distanceToSqr(c)<=8192.*8192.)
            p.connection.send(new ClientboundLevelParticlesPacket(ParticleTypes.END_ROD,true,true,
                c.x,c.y,c.z,-.1875f,done,.1875f,0f,0));
    }
    static void ignite(ServerLevel w,BlockPos q){
        w.playSound(null,q,SoundEvents.FIREWORK_ROCKET_LAUNCH,SoundSource.BLOCKS,4,.5f);
        particles(w,CLOUD,Vec3.atCenterOf(q.above()),24,.48,.08);
    }
    static double smooth(double t){
        return t*t*(3-2*t);
    }
    // Animation only. Start at the mounted nose and keep the first second upright.
    static Vec3 path(Flight f,Point target,double u){
        double age=u*f.duration();
        Vec3 a=f.start().center().add(0,3.4,0),mean=Vec3.ZERO;
        for(var t:f.targets())mean=mean.add(t.center());
        mean=mean.scale(1.0/f.targets().size());
        double turn=smooth(Math.max(0,(age-20)/(f.duration()-20)));
        double split=smooth(Math.max(0,2*u-1));
        Vec3 base=a.lerp(mean,turn).add(target.center().subtract(mean).scale(split));
        // Ease into the climb, then carry momentum through the top of the arc.
        double clock=(age<60?age*age/120:age-30)/(f.duration()-30);
        double arc=Math.min(720,120+f.duration()*.16)*Math.sin(Math.PI*clock);
        double lift=70*smooth(Math.min(1,age/100))*(1-smooth(u));
        return base.add(0,arc+lift,0);
    }
    static Component impactWarning(long ticksLeft){
        return Component.literal("§c⚠ Impact • "+ticksLeft/20+"s");
    }
    static boolean fly(ServerLevel w,Flight f,long time){
        long age=time-f.launch(),left=f.duration()-age;
        boolean ready=true;
        if(left<240)for(int i=0;i<f.targets().size();i++)
            ready&=ready(w,f.targets().get(i),time,f.charge(i).chunks());
        var flight=f;
        if(left<240&&ready)f=Airburst.resolve(w,f);
        if(left<=0)Model.finish(flight);
        if(left<=0&&!ready)return false;
        if(left<=0){
            for(int i=0;i<f.targets().size();i++)new Blast(f.targets().get(i),f.load(i)).strike(w,f.charge(i));
            return true;
        }
        if(left%20==0)for(var p:w.players())if(has(p,"receiver")&&!Pulse.jammed(p,time)){
            for(int i=0;i<f.targets().size();i++)if(f.targets().get(i).center().distanceTo(p.position())<f.charge(i).warning()){
                p.sendOverlayMessage(impactWarning(left));
                w.playSound(null,p.blockPosition(),SoundEvents.BELL_BLOCK,SoundSource.PLAYERS,.7f,1.6f);
                break;
            }
        }
        if(f.duration()==200){
            particles(w,FLAME,f.start().center(),3,.2,.01);
            return false;
        }
        double u=(double)age/f.duration();
        for(int i=0;i<f.targets().size();i++){
            var t=flight.targets().get(i);
            var head=path(flight,t,u);
            var next=path(flight,t,Math.min(1,u+1./f.duration()));
            // Surface height can resolve late. Blend the correction without snapping the model.
            double correction=f.targets().get(i).y()-(double)t.y();
            if(correction!=0){
                head=head.add(0,correction*smooth(1-left/240.),0);
                next=next.add(0,correction*smooth(1-(left-1)/240.),0);
            }
            var forward=next.subtract(head).normalize();
            Model.render(w,flight,i,head,forward,age);
            Exhaust.render(w,flight,head,forward,age);
            if(u<=.5)break;
        }
        return false;
    }
    static double glare(double dot,double distance){
        return Math.max(0,dot)*Math.max(0,1-distance/128);
    }
    // A gap in the loaded terrain isn't a wall. Check loaded blocks without loading the corridor.
    static boolean sight(ServerLevel w,Vec3 source,Vec3 eye){
        Vec3 ray=eye.subtract(source);
        double length=ray.length();
        Vec3 step=ray.scale(1/length);
        int cx=Integer.MIN_VALUE,cz=Integer.MIN_VALUE;
        net.minecraft.world.level.chunk.LevelChunk chunk=null;
        var q=new BlockPos.MutableBlockPos();
        for(int i=1;i<length;i++){
            q.set(source.x+step.x*i,source.y+step.y*i,source.z+step.z*i);
            if(cx!=(q.getX()>>4)||cz!=(q.getZ()>>4)){
                cx=q.getX()>>4;
                cz=q.getZ()>>4;
                chunk=w.getChunkSource().getChunkNow(cx,cz);
            }
            if(chunk!=null&&chunk.getBlockState(q).isSolidRender())return false;
        }
        return true;
    }
    static void flash(ServerLevel w,Vec3 c,Charge charge){flash(w,c,charge,null);}
    static void flash(ServerLevel w,Vec3 c,Charge charge,Burial burial){
        w.playSound(null,c.x,c.y,c.z,SoundEvents.GENERIC_EXPLODE,SoundSource.BLOCKS,8,.55f);
        fallback(w,EXPLOSION_EMITTER,c,4,1,0);
        int ground=w.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
            BlockPos.containing(c).getX(),BlockPos.containing(c).getZ());
        int height=Math.clamp((int)Math.floor(c.y)-ground,0,1000);
        float altitude=new Airburst(height).cue(charge);
        if(burial!=null)altitude=64+burial.mode();
        int scar=burial==null?new Airburst(height).scar(charge):burial.scar(charge);
        for(var p:w.players()){
            var v=c.subtract(p.getEyePosition());
            // Distant observers need only the cloud cue. No extra terrain load or flash rays.
            if(v.lengthSqr()>32768.*32768.)continue;
            boolean visible=v.lengthSqr()<=8192.*8192.&&sight(w,c,p.getEyePosition());
            // A single stationary spark on vanilla. FX recognizes this exact zero-speed tuple.
            p.connection.send(new ClientboundLevelParticlesPacket(ParticleTypes.END_ROD,true,true,
                c.x,c.y,c.z,(float)charge.scale,2*scar+(visible?1f:0f),.0625f+altitude,0f,0));
            double g=glare(p.getLookAngle().dot(v.normalize()),v.length()/charge.scale);
            if(g<=0||!visible||burial!=null&&burial.mode()==Burial.VENT)continue;
            var eye=p.getEyePosition().add(p.getLookAngle().scale(1.3));
            w.sendParticles(p,ColorParticleOption.create(FLASH,0xffffffff),true,true,eye.x,eye.y,eye.z,1+(int)(g*6),-.1,.1,.1,0);
            // Glare fades through the client exposure curve. Blindness would replace the scene with black fog.
        }
        buriedLight(w,c,charge);
    }
    static void buriedLight(ServerLevel w,Vec3 c,Charge charge){
        // Place short-lived light only along unobstructed rays, leaving cover in shadow.
        for(int x=-16;x<=16;x+=4)for(int z=-16;z<=16;z+=4)for(int y=-12;y<=12;y+=6){
            var q=BlockPos.containing(c).offset(x,y,z);
            if(!protectedAt(w,q,0)&&w.isInWorldBounds(q)&&w.getBlockState(q).isAir()&&Blast.cover(w,c,Vec3.atCenterOf(q),true)>0
                &&w.setBlock(q,Blocks.LIGHT.defaultBlockState(),2))state.lights.put(q.asLong(),w.getGameTime()+(int)(24*charge.slow));
        }
    }
    // Negative Gaussian spread leaves vanilla distribution unchanged and identifies fallback VFX.
    static void fallback(ServerLevel w,ParticleOptions type,Vec3 v,int count,double radius,double speed){
        w.sendParticles(type,true,true,v.x,v.y,v.z,count,-Math.max(.001,radius),radius,radius,speed);
    }
    static void cloud(ServerLevel w,Vec3 c,int ticks,Charge charge){
        int age=(int)(ticks/charge.slow);
        double scale=charge.scale;
        if(ticks%2!=0||w.players().stream().noneMatch(p->p.position().distanceToSqr(c)<Math.pow(512+70*scale,2)))return;
        if(age<34){
            double r=(1+age*.42)*scale;
            fallback(w,ParticleTypes.END_ROD,c,60,r*.5,.1);
            fallback(w,FLAME,c,80,r*.55,.12);
            for(int i=0;i<14;i++){
                double a=i*Math.PI/7;
                fallback(w,CLOUD,c.add(Math.cos(a)*ticks*Shockwave.SPEED,0,Math.sin(a)*ticks*Shockwave.SPEED),5,1,.15);
            }
        }
        // Keep a sparse local smoke marker on vanilla clients while FX renders the high cap.
        if(age>230){
            if(ticks%20==0&&age<2700){
                int count=(int)Math.ceil(8*Math.min(1,(2700-age)/1440.));
                fallback(w,CAMPFIRE_SIGNAL_SMOKE,c.add(0,38*scale,0),count,4*scale,.05);
            }
            return;
        }
        if(age<12)return;
        double h=scale*Math.min(62,(age-12)*.58),r=Math.min(24*scale,h*.42);
        for(int j=0;j<5;j++)fallback(w,LARGE_SMOKE,c.add(0,h*j/5,0),16,scale*(1+j*.58),.04);
        for(int j=0;j<12;j++){
            double a=j*Math.PI/6+age*.018;
            var cap=c.add(Math.cos(a)*r,h-4*Math.sin(age*.1),Math.sin(a)*r);
            fallback(w,CAMPFIRE_SIGNAL_SMOKE,cap,5,3*scale,.035);
            fallback(w,age<65?FLAME:LARGE_SMOKE,cap,10,3*scale,.09);
        }
        fallback(w,LARGE_SMOKE,c.add(0,h+3,0),80,r*.54,.05);
    }
    static double field(Vec3 v,long t){
        return field(v,t,state.zones.local(v));
    }
    static double field(Vec3 v,long t,List<Zone> zones){
        double peak=0;
        for(var z:zones){
            double distance=v.distanceTo(z.at().center());
            double radius=z.radius();
            if(distance<radius)peak=Math.max(peak,Math.max(Double.MIN_VALUE,(1-distance/radius)*z.peak(t)));
        }
        return peak;
    }
    static int suit(ServerPlayer p){
        return (id(p.getItemBySlot(EquipmentSlot.HEAD)).equals("hood")?1:0)
            +(id(p.getItemBySlot(EquipmentSlot.CHEST)).equals("coat")?1:0)
            +(id(p.getItemBySlot(EquipmentSlot.LEGS)).equals("pants")?1:0)
            +(id(p.getItemBySlot(EquipmentSlot.FEET)).equals("boots")?1:0);
    }
    static double uptake(double r,int pieces,boolean water){return r*(1-.2*pieces)*(water?1.8:1);}
    static boolean holdingCounter(ServerPlayer p){
        return id(p.getMainHandItem()).equals("counter")||id(p.getOffhandItem()).equals("counter");
    }
    private static final List<Holder<SoundEvent>> GEIGER=new ArrayList<>();
    static {
        for(int n=1;n<=8;n++)GEIGER.add(Holder.direct(SoundEvent.createVariableRangeEvent(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("ashfall",n==1?"geiger":"geiger"+n))));
    }
    // Sample a Poisson count each tick. Compress the range for audible contrast
    // and cap the burst at eight clicks, keeping the packet rate at most 20/s.
    // A small changing ambient meter floor, separate from hazardous dose.
    static double background(long tick){
        return (.1+.025*Math.sin(tick/77.)+.015*Math.cos(tick/31.))/360000000.;
    }
    static int clicks(double field,net.minecraft.util.RandomSource random){
        double mean=.0125+4.8*Math.sqrt(Math.clamp(field,0.,1.));
        double limit=Math.exp(-mean),product=1;
        for(int n=0;n<GEIGER.size();n++){
            product*=random.nextDouble();
            if(product<=limit)return n;
        }
        return GEIGER.size();
    }
    // The FX shader rises on t = age / (20 * slow). Wait for a developed cap,
    // then ease in over two cloud seconds. Each zone keeps its own clock.
    static int ashCount(Vec3 pos,long tick){
        return ashCount(pos,tick,state.zones.weather(tick));
    }
    static int ashCount(Vec3 pos,long tick,List<Zone> storms){
        double amount=0;
        for(var z:storms){
            Charge c=z.charge();
            long age=tick-z.born()-(long)Math.ceil(140*c.slow);
            int duration=z.duration(c);
            if(age<0||age>duration+z.ashRange(c)/2.)continue;
            // The cloud drifts east. Sample a widening plume at the observer,
            // without loading any chunks between the observer and the source.
            double dx=pos.x-z.plume().x()-.5, dz=pos.z-z.plume().z()-.5;
            double distance=Math.hypot(dx,dz);
            double reach=z.ashRange(c);
            if(distance>=reach)continue;
            // Ellipse with the source at one focus. Upwind reach is one quarter.
            double fraction=(distance-.6*dx)/(.4*reach);
            if(fraction>=1)continue;
            long local=age-(long)Math.ceil(Math.max(0,distance-z.radius())/2.);
            if(local<0||local>=duration)continue;
            double u=Math.min(1,Math.min(local+1,duration-local)/(40*c.slow));
            double edge=Math.clamp((fraction-.1)/.9,0.,1.);
            amount=Math.max(amount,(z.air()!=null&&z.air().mode(c)==2?.35:1)*u*u*(3-2*u)*(1-edge*edge*(3-2*edge)));
        }
        return (int)Math.ceil(36*amount);
    }
    static void exposure(ServerLevel w,long t){
        state.lights.entrySet().removeIf(e->{
            if(t<e.getValue())return false;
            var q=BlockPos.of(e.getKey());
            if(w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4)==null)return false;
            if(w.getBlockState(q).getBlock()==Blocks.LIGHT)w.setBlock(q,Blocks.AIR.defaultBlockState(),2);
            return true;
        });
        for(var z:state.zones.weather(t)){
            if(z.ashRange(z.charge())==0)continue;
            long age=t-z.born();
            if(z.burial()!=null&&z.burial().mode()==Burial.VENT){
                if(age<500&&age%4==0)fallback(w,LARGE_SMOKE,z.plume().center().add(0,age*.09,0),30,2+age*.02,.08);
            }else if(age<=2700*z.charge().slow)cloud(w,z.plume().center(),(int)age,z.charge());
        }
        for(var p:w.players()){
            RadiationBoundary.check(p,t);
            boolean meter=holdingCounter(p)&&!Pulse.jammed(p,t);
            if(!meter&&t%4!=0)continue;
            int flakes=ashCount(p.position(),t);
            // Windblown contamination affects the meter and uptake, without
            // extending the suit-only movement boundary across the weather.
            if(t%4==0){
                // A stationary white ash cue carries local cloud density even under a canopy.
                if(flakes>0&&t%12==0)p.connection.send(new ClientboundLevelParticlesPacket(WHITE_ASH,true,true,
                    p.getX(),p.getY()+12,p.getZ(),-.125f,flakes,.125f,0,0));
                if(AshLayers.airborne(w,p.position(),flakes)>0&&w.canSeeSky(p.blockPosition().above()))w.sendParticles(p,WHITE_ASH,false,false,p.getX(),p.getY()+6,p.getZ(),flakes,6,3,6,.025);
            }
            if(!meter&&t%20!=0)continue;
            double field=Shelter.reading(w,p.position(),t);
            double wet=p.isInWater()?Water.carried(w,p.blockPosition(),t):0;
            double r=field+AshLayers.exposure(w,p.position(),t,flakes)+wet;
            if(meter){
                int count=clicks(r,p.getRandom());
                if(count>0)
                    w.playSound(null,p.getX(),p.getEyeY(),p.getZ(),GEIGER.get(count-1),SoundSource.PLAYERS,.45f/(float)Math.pow(count,.23),1f);
                if(t%20==5){
                    String water=field+wet>TRACE&&p.isInWater()?" §cWater contaminated":"";
                    p.sendOverlayMessage(Component.literal("§a☢ Local "+Sickness.rate(r+background(t))+"   §e"+Sickness.reading(p)+water));
                }
            }
            if(t%20==0)Sickness.update(p,r>TRACE?r:0,t);
        }
    }
}
