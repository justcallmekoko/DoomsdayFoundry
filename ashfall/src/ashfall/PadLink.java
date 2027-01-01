package ashfall;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import static net.minecraft.world.level.block.Blocks.*;
import static ashfall.Ashfall.*;

// Follow only live dust and correctly oriented repeaters, never through unloaded terrain.
// A fresh budget at each repeater prevents unrelated power sources extending a run.
final class PadLink {
    record Hop(BlockPos pos,int remaining,Direction out){}
    static BlockPos nearest(ServerPlayer p){
        return state.computers.stream().map(BlockPos::of).filter(q->q.closerToCenterThan(p.position(),6)
            &&p.level().mayInteract(p,q)).min(Comparator.comparingDouble(q->q.distSqr(p.blockPosition()))).orElse(null);
    }
    static boolean valid(ServerPlayer p,BlockPos computer,BlockPos pad){
        var w=p.level();
        return computer!=null&&pad!=null&&computer.closerToCenterThan(p.position(),6)
            &&w.mayInteract(p,computer)&&w.mayInteract(p,pad)&&w.getWorldBorder().isWithinBounds(computer)
            &&w.getWorldBorder().isWithinBounds(pad)&&pad.equals(find(w,computer));
    }
    static BlockPos find(ServerLevel w,BlockPos start){
        if(start==null||!state.computers.contains(start.asLong())||!w.isLoaded(start)||!w.getBlockState(start).is(REDSTONE_BLOCK))return null;
        var queue=new ArrayDeque<Hop>();
        var seen=new HashMap<BlockPos,Integer>();
        queue.add(new Hop(start,15,null));
        BlockPos result=null;
        int visits=0;
        while(!queue.isEmpty()){
            if(++visits>4096)return null;
            var hop=queue.remove();
            for(var d:Direction.values()){
                if(hop.out!=null&&hop.out!=d)continue;
                var q=hop.pos.relative(d);
                if(!w.isLoaded(q))continue;
                var b=w.getBlockState(q);
                if(b.is(POLISHED_BLACKSTONE)||b.is(LODESTONE)){
                    for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
                        var hub=q.offset(x,0,z);
                        if(!LaunchPanel.registered(w,hub)||!w.isLoaded(hub.offset(-1,0,-1))||!w.isLoaded(hub.offset(1,0,1))
                            ||!w.isLoaded(hub.offset(-1,0,1))||!w.isLoaded(hub.offset(1,0,-1))||!Sites.pad(w,hub))continue;
                        if(result!=null&&!result.equals(hub))return null;
                        result=hub;
                    }
                }
                // Vanilla dust climbs solid steps with headroom and descends past open edges.
                if(hop.out==null&&!hop.pos.equals(start)&&d.getAxis().isHorizontal()&&hop.remaining>0
                    &&w.getBlockState(hop.pos).is(REDSTONE_WIRE)&&!b.is(REDSTONE_WIRE)){
                    boolean solid=b.isRedstoneConductor(w,q);
                    var step=solid?q.above():q.below();
                    if((!solid||!w.getBlockState(hop.pos.above()).isRedstoneConductor(w,hop.pos.above()))
                        &&w.getBlockState(step).is(REDSTONE_WIRE)
                        &&w.getBlockState(step).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER)>0
                        &&seen.getOrDefault(step,-1)<hop.remaining-1){
                        seen.put(step,hop.remaining-1);
                        queue.add(new Hop(step,hop.remaining-1,null));
                    }
                }
                int next;
                Direction out=null;
                if(b.is(REDSTONE_WIRE)&&hop.remaining>0&&b.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER)>0){
                    if(d.getAxis().isVertical()&&!hop.pos.equals(start))continue;
                    next=hop.remaining-1;
                }else if(b.is(REPEATER)&&b.getValue(RepeaterBlock.POWERED)&&b.getValue(RepeaterBlock.FACING)==d.getOpposite()){
                    next=15;
                    out=d;
                }else continue;
                if(seen.getOrDefault(q,-1)>=next)continue;
                seen.put(q,next);
                queue.add(new Hop(q,next,out));
            }
        }
        return result;
    }
}
