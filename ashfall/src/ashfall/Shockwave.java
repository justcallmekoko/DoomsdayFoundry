package ashfall;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import static ashfall.Ashfall.*;

// Gameplay wave, two blocks per tick. Inspect only loaded chunks and use section
// palettes to skip ordinary terrain. Recheck the block and cover on arrival.
final class Shockwave {
    static final int SPEED=2;
    Scour scan;
    TreeMap<Integer,ArrayDeque<Long>> arrivals=new TreeMap<>();
    int queued;
    Shockwave(Point at,int radius,long born){scan=new Scour(at,radius,born);}
    static boolean glass(BlockState s){
        var b=s.getBlock();
        return b==Blocks.GLASS||b==Blocks.TINTED_GLASS||b==Blocks.GLASS_PANE
            ||b instanceof StainedGlassBlock||b instanceof StainedGlassPaneBlock;
    }
    static boolean fragile(BlockState s){
        return glass(s)||s.is(BlockTags.WOOL)||s.is(BlockTags.WOOL_CARPETS)
            ||s.is(Blocks.COBWEB)||s.is(Blocks.HAY_BLOCK)||s.is(Blocks.SCAFFOLDING);
    }
    boolean step(ServerLevel w,long now,long deadline){
        long age=now-scan.born;
        var chunks=scan.order();
        var origin=scan.origin.pos();
        int radius=scan.radius;
        int ops=0,effects=0;
        while(ops++<512 && System.nanoTime()<deadline){
            if(!arrivals.isEmpty()&&arrivals.firstKey()<=age){
                var batch=arrivals.firstEntry().getValue();
                var q=BlockPos.of(batch.removeFirst());
                queued--;
                if(batch.isEmpty())arrivals.pollFirstEntry();
                if(w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4)==null
                    ||!w.getWorldBorder().isWithinBounds(q)||protectedAt(w,q,0))continue;
                var s=w.getBlockState(q);
                if(!fragile(s)||s.hasBlockEntity()||s.getDestroySpeed(w,q)<0)continue;
                if(!glass(s)&&origin.distSqr(q)>radius*radius*.64)continue;
                if(Blast.cover(w,scan.origin.center(),Vec3.atCenterOf(q),false)<=0)continue;
                // Keep representative sounds and shards without broadcasting
                // a separate level event for every pane in a large facade.
                if(effects++<6)w.destroyBlock(q,false);
                else w.setBlockAndUpdate(q,s.getFluidState().createLegacyBlock());
                continue;
            }
            if(scan.chunk>=chunks.size())return arrivals.isEmpty();
            var pos=chunks.get(scan.chunk);
            if(scan.distance(pos)>age*SPEED+12||queued>=8192)return false;
            var chunk=w.getChunkSource().getChunkNow(pos.x(),pos.z());
            if(chunk==null||!w.getWorldBorder().isWithinBounds(pos)){
                scan.chunk++;scan.column=0;continue;
            }
            var sections=chunk.getSections();
            if(scan.column>=sections.length){scan.chunk++;scan.column=0;continue;}
            int y0=chunk.getMinY()+scan.column*16;
            var section=sections[scan.column++];
            if(y0>origin.getY()+radius||y0+15<origin.getY()-radius||
                section.hasOnlyAir()||!section.maybeHas(Shockwave::fragile))continue;
            for(int i=0;i<4096;i++){
                int x=i&15,y=i>>8,z=(i>>4)&15;
                var s=section.getBlockState(x,y,z);
                if(s.isAir()||!fragile(s))continue;
                var q=new BlockPos(pos.getBlockX(x),y0+y,pos.getBlockZ(z));
                double d=origin.distSqr(q);
                if(d>radius*radius)continue;
                int tick=(int)Math.ceil(Math.sqrt(d)/SPEED);
                arrivals.computeIfAbsent(tick,k->new ArrayDeque<>()).addLast(q.asLong());
                queued++;
            }
        }
        return false;
    }
}
