package ashfall;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static ashfall.Ashfall.*;

// Selectively strip vegetation outside the excavation area. Keep the soil level intact.
final class WindDamage {
    static boolean soil(BlockState s){
        return s.is(BlockTags.DIRT)||s.is(GRASS_BLOCK)||s.is(PODZOL)||s.is(MYCELIUM)||s.is(MOSS_BLOCK);
    }
    static boolean grass(BlockState s){return s.is(SHORT_GRASS)||s.is(TALL_GRASS)||s.is(FERN)||s.is(LARGE_FERN);}
    static boolean leaves(BlockState s){return s.is(BlockTags.LEAVES)&&!s.getValueOrElse(PERSISTENT,false);}
    static int apply(ServerLevel w,BlockPos top,Point origin,double strength){
        int x=top.getX(),z=top.getZ();
        double patch=Scour.speckle(x>>3,z>>3)/65535.;
        int seed=Scour.speckle(x,z);
        // Low plants thin out more gradually than tree damage near the burn line.
        var surface=w.getBlockState(top);
        boolean low=grass(surface)||surface.is(GRASS_BLOCK)||surface.is(BlockTags.FLOWERS);
        double chance=low?strength*(2-strength):strength;
        if(.65*patch+.35*seed/65535.>chance)return 0;
        int edits=0,logs=0;
        boolean canopy=false;
        var q=top;
        for(int i=0;i<48&&q.getY()>w.getMinY();i++,q=q.below()){
            var s=w.getBlockState(q);
            if(s.isAir())continue;
            if(!s.getFluidState().isEmpty())break;
            if(leaves(s)||grass(s)||s.is(SNOW)||s.is(BlockTags.FLOWERS)){
                if(!canopy&&leaves(s)&&(seed&3)==0){
                    var debris=new BlockParticleOption(ParticleTypes.BLOCK,s);
                    for(var p:w.players())if(p.distanceToSqr(x,q.getY(),z)<32*32)
                        w.sendParticles(p,debris,false,false,x+.5,q.getY()+.5,z+.5,5,.42,.38,.42,.13);
                }
                canopy|=leaves(s);
                if(BlastDrops.remove(w,q,s,3))edits++;
            }else if(s.is(BlockTags.LOGS)&&s.getValueOrElse(AXIS,Direction.Axis.Y)==Direction.Axis.Y){
                logs++;
            }else{
                if(!soil(s))break;
                if(s.is(GRASS_BLOCK)&&w.setBlock(q,DIRT.defaultBlockState(),2))edits++;
                if(canopy&&logs>=3)edits+=breakTree(w,q,logs,seed,origin);
                break;
            }
        }
        return edits;
    }
    private static int breakTree(ServerLevel w,BlockPos ground,int logs,int seed,Point origin){
        var log=w.getBlockState(ground.above());
        if(!log.is(BlockTags.LOGS)||!log.hasProperty(AXIS))return 0;
        for(int i=1;i<=logs;i++)if(!w.getBlockState(ground.above(i)).equals(log))return 0;
        int mode=(seed>>4)%3;
        int keep=switch(mode){case 0->0;case 1->logs/2;default->1;};
        int removed=0,placed=0;
        for(int i=logs;i>keep;i--){
            if(!w.setBlock(ground.above(i),AIR.defaultBlockState(),3))break;
            removed++;
        }
        int dx=ground.getX()-origin.x(),dz=ground.getZ()-origin.z();
        var dir=Math.abs(dx)>Math.abs(dz)?(dx>0?Direction.EAST:Direction.WEST):(dz>0?Direction.SOUTH:Direction.NORTH);
        for(int i=1;mode==2&&i<=Math.min(removed,8);i++){
            var p=ground.above().relative(dir,i);
            if(!w.getWorldBorder().isWithinBounds(p)||protectedAt(w,p,0)||
                w.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)==null)break;
            var dest=w.getBlockState(p);
            if(!(dest.isAir()||grass(dest))||!soil(w.getBlockState(p.below())))break;
            if(grass(dest))BlastDrops.remove(w,p,dest,3);
            if(w.setBlock(p,log.setValue(AXIS,dir.getAxis()),3))placed++;
        }
        int lost=removed-placed;
        if(lost>0)BlastDrops.collect(w,ground.above(logs),new net.minecraft.world.item.ItemStack(log.getBlock(),lost));
        return removed+placed;
    }
}
