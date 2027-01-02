package ashfall;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import static ashfall.Ashfall.*;

// Gameplay wave, two blocks per tick. Inspect only loaded chunks and use section
// palettes to skip ordinary terrain. Recheck the block and cover on arrival.
final class Shockwave {
    static final int SPEED=2;
    Scour scan;
    TreeMap<Integer,ArrayDeque<Long>> arrivals=new TreeMap<>();
    int queued;
    Shockwave(Point at,int radius,long born){scan=new Scour(at,radius,born);}
    // Old saves already applied the instant hit. Their absent living radius stays zero.
    int livingRadius;
    Set<UUID> hit;
    Shockwave(Point at,int radius,long born,int livingRadius){
        this(at,radius,born);
        this.livingRadius=livingRadius;
        hit=new HashSet<>();
    }
    boolean active(long now){
        return livingRadius>0&&now>=scan.born&&(now-scan.born)*SPEED<livingRadius;
    }
    void affect(ServerLevel w,long now,List<LivingEntity> targets){
        long age=now-scan.born;
        if(livingRadius<=0||age<0||(age-1)*SPEED>=livingRadius)return;
        var center=scan.origin.center();
        double front=Math.min(livingRadius,age*SPEED),previous=(age-1)*SPEED;
        for(var e:targets){
            if(!e.isAlive()||e.isSpectator()||e.isInvulnerable()||e instanceof Player p&&p.isCreative())continue;
            double squared=e.distanceToSqr(center);
            // Include feet resting on the very last affected surface block.
            if(squared>livingRadius*livingRadius&&squared<=(livingRadius+2)*(livingRadius+2)
                    &&e.onGround()&&scan.origin.pos().distSqr(e.getOnPos())<=livingRadius*livingRadius)
                squared=(double)livingRadius*livingRadius;
            if(squared>front*front||hit.contains(e.getUUID()))continue;
            // Catch inward motion through the shell, but never hit a late arrival behind it.
            if(previous>=0&&squared<=previous*previous&&center.distanceToSqr(e.xo,e.yo,e.zo)<=previous*previous)continue;
            if(!hit.add(e.getUUID()))continue;
            double falloff=1-Math.sqrt(squared)/livingRadius;
            // Cover absorbs the direct force. Leave a small residual hit inside the terrain footprint.
            double exposure=.10+.90*Blast.cover(w,center,e.getEyePosition(),false,true);
            float damage=(float)((1+128*Math.pow(falloff,1.45))*exposure);
            double push=(.20+4.40*Math.sqrt(falloff))*exposure;
            var direction=e.position().subtract(center).normalize();
            // Independent waves can overlap within the normal hurt cooldown.
            // Keep armor and other vanilla damage checks, and never shorten an existing cooldown.
            int cooldown=e.damageCooldownTime;
            try{
                e.damageCooldownTime=0;
                e.hurtServer(w,w.damageSources().explosion(null,null),damage);
            }finally{
                if(cooldown>e.damageCooldownTime)e.damageCooldownTime=cooldown;
            }
            e.push(direction.scale(push).add(0,.27*push,0));
            e.syncVelocity=true;
        }
    }
    static boolean glass(BlockState s){
        var b=s.getBlock();
        return b==Blocks.GLASS||b==Blocks.TINTED_GLASS||b==Blocks.GLASS_PANE
            ||b instanceof StainedGlassBlock||b instanceof StainedGlassPaneBlock;
    }
    static boolean fragile(BlockState s){
        return glass(s)||s.is(BlockTags.WOOL)||s.is(BlockTags.WOOL_CARPETS)
            ||s.is(Blocks.COBWEB)||s.is(Blocks.HAY_BLOCK)||s.is(Blocks.SCAFFOLDING);
    }
    // False means we still need the target or part of the cover ray.
    static boolean strike(ServerLevel w,Point at,int radius,BlockPos q,int[] effects){
        return strike(w,at,radius,q,effects,null);
    }
    static boolean strike(ServerLevel w,Point at,int radius,BlockPos q,int[] effects,DeferredWave pending){
        if(!w.getWorldBorder().isWithinBounds(q)||protectedAt(w,q,0))return true;
        if(w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4)==null)return false;
        var s=w.getBlockState(q);
        if(!fragile(s)||s.hasBlockEntity()||s.getDestroySpeed(w,q)<0)return true;
        if(!glass(s)&&at.pos().distSqr(q)>radius*radius*.64)return true;
        double cover=Blast.trace(w,at.center(),Vec3.atCenterOf(q),false,false,-1,pending);
        if(cover<0)return false;
        if(cover>0){
            BlastDrops.remove(w,q,s,3,effects[0]++<6);
        }
        return true;
    }
    boolean step(ServerLevel w,long now,long deadline){
        long age=now-scan.born;
        var chunks=scan.order();
        var origin=scan.origin.pos();
        int radius=scan.radius;
        int ops=0;
        int[] effects={0};
        while(ops++<512 && System.nanoTime()<deadline){
            if(!arrivals.isEmpty()&&arrivals.firstKey()<=age){
                var batch=arrivals.firstEntry().getValue();
                var q=BlockPos.of(batch.removeFirst());
                queued--;
                if(batch.isEmpty())arrivals.pollFirstEntry();
                if(!strike(w,scan.origin,radius,q,effects)){
                    DeferredWave.defer(scan,ChunkPos.containing(q),-1).pending().add(q.asLong());
                }
                continue;
            }
            if(scan.chunk>=chunks.size())return arrivals.isEmpty()&&!active(now);
            var pos=chunks.get(scan.chunk);
            if(scan.distance(pos)>age*SPEED+12||queued>=8192)return false;
            var chunk=w.getChunkSource().getChunkNow(pos.x(),pos.z());
            if(chunk==null||!w.getWorldBorder().isWithinBounds(pos)){
                if(chunk==null&&w.getWorldBorder().isWithinBounds(pos))
                    DeferredWave.defer(scan,pos,scan.column);
                scan.chunk++;scan.column=0;continue;
            }
            var sections=chunk.getSections();
            if(scan.column>=sections.length){scan.chunk++;scan.column=0;continue;}
            candidates(chunk,pos,scan.column++,origin,radius,(q,d)->{
                int tick=(int)Math.ceil(Math.sqrt(d)/SPEED);
                arrivals.computeIfAbsent(tick,k->new ArrayDeque<>()).addLast(q.asLong());
                queued++;
            });
        }
        return false;
    }
    static void candidates(net.minecraft.world.level.chunk.LevelChunk chunk,ChunkPos pos,int index,
                           BlockPos origin,int radius,java.util.function.ObjDoubleConsumer<BlockPos> add){
        int y0=chunk.getMinY()+index*16;
        var section=chunk.getSections()[index];
        if(y0>origin.getY()+radius||y0+15<origin.getY()-radius||
            section.hasOnlyAir()||!section.maybeHas(Shockwave::fragile))return;
        for(int i=0;i<4096;i++){
            int x=i&15,y=i>>8,z=(i>>4)&15;
            var s=section.getBlockState(x,y,z);
            if(s.isAir()||!fragile(s))continue;
            var q=new BlockPos(pos.getBlockX(x),y0+y,pos.getBlockZ(z));
            double d=origin.distSqr(q);
            if(d>radius*radius)continue;
            add.accept(q,d);
        }
    }
}
