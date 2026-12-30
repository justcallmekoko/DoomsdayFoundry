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
        float target,released;
        // Keep the previous mesh covered through network delivery and chunk rebuild.
        // If progress stops arriving, ease back to the original time-based effect.
        boolean pending(long now){return seen>=0&&now-seen<180&&released<1024;}
        float advance(long now){
            if(seen<0)return 2048;
            float goal=now-seen<60?Math.max(0,target-16):2048;
            released=Math.min(goal,released+Math.clamp(now-updated,0L,20L)*12);
            updated=now;
            return released;
        }
    }
    record Burst(Vec3 pos,long tick,boolean visible,float altitude,float scale,Terrain terrain){
        int life(){return Math.round(900*(1+.5f*scale));}
    }
    static final List<Burst> live=new ArrayList<>(LIMIT);
    static WeakReference<ClientLevel> world=new WeakReference<>(null);
    static final Deque<Burst> overflow=new ArrayDeque<>();
    static boolean confirmed;
    static boolean failed;
    static long ashTick=-100,skyTick=-1,weatherStart;
    static float cover,target;
    static boolean darkened;
    static void update(ClientLevel level){
        if(world.get()!=level){
            live.clear();
            world=new WeakReference<>(level);
            overflow.clear();
            confirmed=darkened=false;
            cover=target=0;
            ashTick=-100;
            skyTick=-1;
        }
        if(level!=null&&!live.isEmpty()){
            long now=level.getGameTime();
            live.removeIf(b->now-b.tick>=b.life()&&!b.terrain.pending(now)||b.tick>now);
            overflow.removeIf(b->now-b.tick>=b.life()||b.tick>now);
        }
    }
    public static synchronized boolean receive(ClientLevel level,ClientboundLevelParticlesPacket p){
        if(failed||!p.overrideLimiter()||!p.alwaysShow())return false;
        update(level);
        if(p.particle()==ParticleTypes.END_ROD&&p.count()==0&&p.xMaxSpeed()==0
                &&p.xDist()==-.1875f&&p.zDist()==.1875f&&p.yDist()>=0&&p.yDist()<=1200){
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
        if(p.particle()==ParticleTypes.END_ROD&&p.count()==0&&(p.xDist()==.03125f||p.xDist()>=.8f&&p.xDist()<=9f)&&p.zDist()>=.0625f&&p.zDist()<=64.0625f&&p.zDist()%1f==.0625f
            &&p.xMaxSpeed()==0&&(p.yDist()==0||p.yDist()==1)){
            if(!Double.isFinite(p.x()+p.y()+p.z()))return false;
            Burst b=new Burst(new Vec3(p.x(),p.y(),p.z()),level.getGameTime(),p.yDist()==1,p.zDist()-.0625f,p.xDist()==.03125f?1:p.xDist(),new Terrain());
            if(Boolean.getBoolean("ashfall.test"))System.out.println("FX SCALE "+b.scale+" tick="+b.tick+" life="+b.life());
            if(live.size()==LIMIT){
                // Retire the oldest cooling cloud before dropping a new flash.
                live.stream().filter(old->b.tick-old.tick>=old.life()*0.4)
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
        if(live.isEmpty()&&cover==0)return;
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
            for(int i=0;i<LIMIT;i++){
                if(i<live.size()){
                    Burst b=live.get(i);
                    var rel=b.pos.subtract(cam.pos);
                    bytes.putFloat((float)rel.x).putFloat((float)rel.y).putFloat((float)rel.z)
                        .putFloat((mc.level.getGameTime()-b.tick+partial)/20f);
                }else bytes.putLong(0).putLong(0);
            }
            for(int i=0;i<LIMIT;i++)bytes.putFloat(i<live.size()&&live.get(i).visible?1:0);
            bytes.putFloat(live.size()).putFloat(REDUCED?0:state.optionsRenderState.screenEffectScale)
                .putFloat(live.size()>1?Math.min(SAMPLES,48):SAMPLES).putFloat(RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2)
                .putFloat(16f*mc.options.getEffectiveRenderDistance());
            for(int i=0;i<LIMIT;i++)bytes.putFloat(i<live.size()?live.get(i).altitude:0);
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
            for(int i=0;i<LIMIT;i++)bytes.putFloat(i<live.size()?live.get(i).terrain.advance(now):2048);
            bytes.putFloat(0);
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
