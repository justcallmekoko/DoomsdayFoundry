package ashfallfx;

import ashfallfx.mixin.*;
import java.lang.ref.WeakReference;
import java.nio.*;
import java.util.*;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import org.joml.Matrix4f;

public final class Thermal {
    static final Identifier ID=Identifier.parse("ashfallfx:thermal");
    static final int LIMIT=3;
    static final boolean REDUCED=Boolean.getBoolean("ashfall.reduced");
    static final int SAMPLES=Boolean.getBoolean("ashfall.low")?36:72;
    static final ByteBuffer bytes=ByteBuffer.allocateDirect(352).order(ByteOrder.nativeOrder());
    static final Matrix4f vp=new Matrix4f(),inv=new Matrix4f();
    static final class Terrain {
        long seen=-100,updated=-1;
        float target,released,scar;
        // Keep the previous mesh covered through network delivery and chunk rebuild.
        // If progress stops arriving, ease back to the original time-based effect.
        boolean pending(long now){return seen>=0&&now-seen<180&&released<4096;}
        float advance(long now){
            if(seen<0)return 8192;
            float goal=now-seen<60?Math.max(0,target-16):8192;
            released=Math.min(goal,released+Math.clamp(now-updated,0L,20L)*12);
            updated=now;
            return released;
        }
    }
    record Burst(Vec3 pos,long tick,boolean visible,float altitude,float scale,Terrain terrain){
        int life(){return altitude>=1024?420:altitude==65?180:altitude==66?900:Math.round(2700*(1+.5f*scale));}
    }
    static final List<Burst> live=new ArrayList<>(LIMIT);
    static WeakReference<ClientLevel> world=new WeakReference<>(null);
    static final Deque<Burst> overflow=new ArrayDeque<>();
    static boolean confirmed;
    static boolean failed;
    static long ashTick=-100,skyTick=-1,weatherStart;
    static float cover,target;
    // Adapt in stops, using game time so pausing and frame rate cannot change the response.
    static double meterTime=-1;
    static float stops;
    static float meter(Burst b,Vec3 rel,float seconds){
        if(!b.visible||b.altitude==66||seconds<.18f)return 0;
        float slow=1+.5f*b.scale;
        float age=seconds/slow;
        if(age>=10)return 0;
        var source=new org.joml.Vector4f((float)rel.x,(float)rel.y+b.scale*Math.min(10,age*5),
            (float)rel.z,1);
        vp.transform(source);
        if(source.w<=.01f)return 0;
        float x=source.x/source.w,y=source.y/source.w;
        float edge=Math.clamp((1.18f-Math.max(Math.abs(x),Math.abs(y)))/.4f,0f,1f);
        double weight=edge*edge*(3-2*edge)*Math.exp(-.82*(x*x+y*y));
        double distance=rel.length()/(350*b.scale);
        double cooling=Math.exp(-Math.max(0,age-.4)*.57)*Math.min(1,10-age);
        return (float)(4.7*weight*cooling/(1+Math.pow(distance,1.42)));
    }
    // Sample the luminous sky as well as the source. A nearby wall should
    // let exposure recover even if the burst started in clear view.
    static float opening(Vec3 rel,float scale,java.util.function.Predicate<Vec3> unobstructed){
        Vec3 side=new Vec3(rel.z,0,-rel.x).normalize().scale(scale*20);
        int clear=0;
        for(int i=-2;i<=2;i++){
            Vec3 ray=rel.add(side.scale(i)).add(0,scale*(i==0?0:30-5*i*i),0);
            if(unobstructed.test(ray.scale(Math.min(1,48/Math.max(.01,ray.length())))))clear++;
        }
        return clear*.2f;
    }
    static float opening(Minecraft mc,Vec3 eye,Vec3 rel,float scale){
        var camera=mc.getCameraEntity();
        if(camera==null)return 0;
        return opening(rel,scale,offset->{
            Vec3 end=eye.add(offset);
            var hit=mc.level.clip(new ClipContext(eye,end,ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE,camera));
            return hit.getType()==HitResult.Type.MISS;
        });
    }
    static float adapt(double time,float goal){
        double dt=meterTime<0?0:Math.clamp(time-meterTime,0.,20.)/20;
        meterTime=time;
        stops+=(goal-stops)*(1-Math.exp(-dt/(goal>stops?.16:1.15)));
        if(stops<.001f&&goal==0)stops=0;
        return stops;
    }
    static boolean darkened;
    static void update(ClientLevel level){
        if(world.get()!=level){
            live.clear();
            world=new WeakReference<>(level);
            overflow.clear();
            confirmed=darkened=false;
            cover=target=stops=0;
            meterTime=-1;
            ashTick=-100;
            skyTick=-1;
        }
        if(level!=null&&!live.isEmpty())expire(level.getGameTime());
    }
    static void expire(long now){
        // A time sync just after the flash can put the client a few ticks behind its start.
        // World changes clear both queues in update. Allow one sync interval of clock skew.
        live.removeIf(b->now-b.tick>=b.life()&&!b.terrain.pending(now)||b.tick>now+20);
        overflow.removeIf(b->now-b.tick>=b.life()||b.tick>now+20);
    }
    public static synchronized boolean receive(ClientLevel level,ClientboundLevelParticlesPacket p){
        if(failed||!p.overrideLimiter()||!p.alwaysShow())return false;
        update(level);
        if(p.particle()==ParticleTypes.END_ROD&&p.count()==0&&p.xMaxSpeed()==0
                &&p.xDist()==-.1875f&&p.zDist()==.1875f&&p.yDist()>=0&&p.yDist()<=4096){
            for(var b:live)if(b.pos.distanceToSqr(p.x(),p.y(),p.z())<.001){
                var terrain=b.terrain;
                terrain.target=Math.max(terrain.target,p.yDist());
                terrain.seen=level.getGameTime();
                if(Boolean.getBoolean("ashfall.test"))System.out.println("FX TERRAIN age="+(terrain.seen-b.tick)+" done="+terrain.target);
            }
            return true;
        }
        if(p.particle()==ParticleTypes.WHITE_ASH&&p.count()==0&&p.xDist()==-.125f&&p.zDist()==.125f
                &&p.yDist()>=1&&p.yDist()<=36&&p.xMaxSpeed()==0){
            if(cover==0&&target==0)weatherStart=level.getGameTime();
            ashTick=level.getGameTime();
            target=(float)Math.sqrt(p.yDist()/36f);
            return true;
        }
        if(p.particle()==ParticleTypes.END_ROD&&p.count()==0&&(p.xDist()==.03125f||p.xDist()>=.8f&&p.xDist()<=9f)&&p.zDist()>=.0625f&&p.zDist()<=1535.0625f&&p.zDist()%1f==.0625f
            &&p.xMaxSpeed()==0&&(p.yDist()>=0&&p.yDist()<=8193&&p.yDist()%1==0)){
            if(!Double.isFinite(p.x()+p.y()+p.z()))return false;
            Burst b=new Burst(new Vec3(p.x(),p.y(),p.z()),level.getGameTime(),p.yDist()%2==1,p.zDist()-.0625f,p.xDist()==.03125f?1:p.xDist(),new Terrain());
            // The stationary cue packs the server's exact radius above the visibility bit.
            b.terrain.scar=(int)p.yDist()/2;
            if(Boolean.getBoolean("ashfall.test"))System.out.println("FX SCALE "+b.scale+" tick="+b.tick+" life="+b.life());
            if(live.size()==LIMIT){
                // Retire the oldest cooling cloud before dropping a new flash.
                live.stream().filter(old->b.tick-old.tick>=old.life()*.4)
                    .min(Comparator.comparingLong(Burst::tick)).ifPresent(live::remove);
            }
            if(live.size()==LIMIT){
                if(overflow.size()>=24)overflow.removeFirst();
                overflow.addLast(b);
                return false;
            }
            live.add(b);
            return true;
        }
        if(p.xDist()>=0||live.isEmpty())return false;
        // Vanilla fallback particles bypass DH depth, so even the opening
        // particle packet would otherwise draw in front of a distant ridge.
        boolean composite=confirmed||Horizon.view()!=null;
        if(p.particle().getType()==ParticleTypes.FLASH)return p.xDist()==-.1f&&(REDUCED||composite||Minecraft.getInstance().gameRenderer.gameRenderState().optionsRenderState.screenEffectScale==0);
        if(!composite||p.yDist()!=p.zDist()||Math.abs(p.xDist()+p.yDist())>.0011)return false;
        double nearest=820*820;
        for(Burst b:live)nearest=Math.min(nearest,b.pos.distanceToSqr(p.x(),p.y(),p.z()));
        for(Burst b:overflow)if(b.pos.distanceToSqr(p.x(),p.y(),p.z())<nearest)return false;
        return nearest<820*820;
    }
    public static synchronized void draw(GameRenderer renderer,GraphicsResourceAllocator pool,Matrix4f projection){
        if(failed)return;
        var mc=Minecraft.getInstance();
        update(mc.level);
        if(mc.level==null)return;
        long now=mc.level.getGameTime();
        if(now-ashTick>28||now<ashTick)target=0;
        if(skyTick!=now){
            float dt=skyTick<0?1:Math.clamp(now-skyTick,1,20);
            float sky=target;
            if(sky>0&&mc.player!=null){
                int light=mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY,mc.player.blockPosition().above());
                sky*=Math.clamp(light/12f,0f,1f);
            }
            cover+=(sky-cover)*(1-(float)Math.exp(-dt/(sky>cover?26:65)));
            skyTick=now;
            if(cover<.001f&&sky==0)cover=0;
            if(!darkened&&cover>.8f&&Boolean.getBoolean("ashfall.test")){
                System.out.println("FX OVERCAST tick="+now+" density="+cover);
                darkened=true;
            }
        }
        if(live.isEmpty()){stops=0;meterTime=-1;if(cover==0&&confirmed)return;} // Compile once before the first flash.
        try{
            var state=renderer.gameRenderState();
            var cam=state.levelRenderState.cameraRenderState;
            var chain=mc.getShaderManager().getPostChain(ID,LevelTargetBundle.MAIN_TARGETS);
            if(chain==null)throw new IllegalStateException("Missing thermal pass");
            float partial=mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            vp.set(projection).mul(cam.viewRotationMatrix);
            vp.invert(inv);
            if(live.size()>1)live.sort(Comparator.comparingDouble(b->-b.pos.distanceToSqr(cam.pos)));
            bytes.clear();
            vp.get(0,bytes);
            inv.get(64,bytes);
            bytes.position(128);
            float brightest=0;
            for(int i=0;i<LIMIT;i++){
                if(i<live.size()){
                    Burst b=live.get(i);
                    var rel=b.pos.subtract(cam.pos);
                    float seconds=Math.max(0,now-b.tick+partial)/20f;
                    float ev=meter(b,rel,seconds);
                    if(ev>brightest&&!REDUCED&&state.optionsRenderState.screenEffectScale>0)
                        brightest=Math.max(brightest,ev*opening(mc,cam.pos,rel,b.scale));
                    bytes.putFloat((float)rel.x).putFloat((float)rel.y).putFloat((float)rel.z)
                        .putFloat(seconds);
                }else bytes.putLong(0).putLong(0);
            }
            for(int i=0;i<LIMIT;i++)bytes.putFloat(i<live.size()&&live.get(i).visible?1:0);
            bytes.putFloat(live.size()).putFloat(REDUCED?0:state.optionsRenderState.screenEffectScale)
                .putFloat(live.size()>1?Math.min(SAMPLES,48):SAMPLES).putFloat(RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2)
                .putFloat(16f*mc.options.getEffectiveRenderDistance());
            for(int i=0;i<LIMIT;i++)bytes.putFloat(i<live.size()?live.get(i).altitude+2048*live.get(i).terrain.scar:0);
            // Fourth component is free. Scale the flash fill with sky darkness.
            bytes.putFloat(Math.clamp(mc.level.getSkyDarken()/11f,0f,1f));
            // Keep each cloud's turbulence stable when the camera or sort order changes.
            for(int i=0;i<4;i++){
                if(i>=live.size()){bytes.putFloat(0);continue;}
                var p=live.get(i).pos;
                bytes.putFloat(Math.floorMod((long)Math.floor(p.x)*31+(long)Math.floor(p.z)*13,251)*.125f);
            }
            bytes.putFloat(236,(now-weatherStart+partial)/20f);
            for(int i=0;i<LIMIT;i++)bytes.putFloat(i<live.size()?live.get(i).scale:0);
            bytes.putFloat(cover);
            for(int i=0;i<LIMIT;i++)bytes.putFloat(i<live.size()?live.get(i).terrain.advance(now):8192);
            bytes.putFloat(adapt(now+partial,brightest));
            Horizon.write(bytes);
            bytes.flip();
            process(chain,renderer,pool);
            if(!confirmed&&Boolean.getBoolean("ashfall.test"))System.out.println("FX PASS samples="+SAMPLES+" reduced="+REDUCED);
            confirmed=true;
        }catch(RuntimeException ex){
            failed=true;
            live.clear();
            System.err.println("Ashfall FX disabled. Falling back to server particles. "+ex);
        }
    }
    static void process(PostChain chain,GameRenderer renderer,GraphicsResourceAllocator pool){
        var pass=((Passes)chain).ashfallPasses().getFirst();
        var map=((Uniforms)pass).ashfallUniforms();
        GpuBuffer buffer=map.get("Ashfall");
        var device=RenderSystem.getDevice();
        if((buffer.usage()&GpuBuffer.USAGE_COPY_DST)==0){
            var writable=device.createBuffer(()->"Ashfall camera and impacts",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,bytes.capacity());
            map.put("Ashfall",writable);
            buffer.close();
            buffer=writable;
        }
        device.createCommandEncoder().writeToBuffer(buffer.slice(),bytes);
        chain.process(renderer.mainRenderTarget(),pool);
    }
}
