package ashfall;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static ashfall.Ashfall.*;

public final class Pulse {
    static final int RADIUS=96, TICKS=160;
    static boolean jammed(ServerPlayer p,long now){
        return state.zones.local(p.position()).stream().anyMatch(z->z.air()!=null&&z.air().mode(z.charge())==3
            &&now>=z.born()&&now-z.born()<TICKS&&Math.hypot(p.getX()-z.at().x()-.5,p.getZ()-z.at().z()-.5)<=RADIUS);
    }
    public static boolean hold(ServerLevel w,BlockPos pos,BlockState block){
        if(state==null||w!=w.getServer().overworld()||block.getValue(BlockStateProperties.LIT))return false;
        var now=w.getGameTime();
        long end=now;
        for(var z:state.zones.local(new Point(pos).center())){
            if(z.air()==null||z.air().mode(z.charge())!=3||now<z.born()||now-z.born()>=TICKS)continue;
            if(Math.hypot(pos.getX()-z.at().x(),pos.getZ()-z.at().z())<=RADIUS)end=Math.max(end,z.born()+TICKS);
        }
        if(end<=now||protectedAt(w,pos,0))return false;
        w.scheduleTick(pos,block.getBlock(),(int)(end-now));
        return true;
    }
    static boolean torch(BlockState s){
        return (s.is(Blocks.REDSTONE_TORCH)||s.is(Blocks.REDSTONE_WALL_TORCH))&&s.getValue(BlockStateProperties.LIT);
    }
    // Vanilla torch ticks re-evaluate the input, even after saving and reloading.
    static void start(ServerLevel w,Point at){
        int remaining=256;
        for(int dx=-6;dx<=6;dx++)for(int dz=-6;dz<=6;dz++){
            var chunk=w.getChunkSource().getChunkNow((at.x()>>4)+dx,(at.z()>>4)+dz);
            if(chunk==null)continue;
            var sections=chunk.getSections();
            for(int i=0;i<sections.length;i++){
                var section=sections[i];
                if(section.hasOnlyAir()||!section.maybeHas(Pulse::torch))continue;
                for(int k=0;k<4096;k++){
                    int x=k&15,z=(k>>4)&15,y=k>>8;
                    var s=section.getBlockState(x,y,z);
                    if(!torch(s))continue;
                    var q=new BlockPos(chunk.getPos().getBlockX(x),chunk.getMinY()+16*i+y,chunk.getPos().getBlockZ(z));
                    if(Math.hypot(q.getX()-at.x(),q.getZ()-at.z())>RADIUS||protectedAt(w,q,0)||!w.getWorldBorder().isWithinBounds(q))continue;
                    w.scheduleTick(q,s.getBlock(),TICKS);
                    w.setBlockAndUpdate(q,s.setValue(BlockStateProperties.LIT,false));
                    if(--remaining==0)return;
                }
            }
        }
    }
}
