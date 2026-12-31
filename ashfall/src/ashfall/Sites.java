package ashfall;

import java.util.Random;
import java.util.Queue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;

public final class Sites {
    // Decoration runs on worker threads. The server drains these records into its world save.
    static final Queue<Long> deposits=new java.util.concurrent.ConcurrentLinkedQueue<>();
    // One buried vault per 32 x 32 chunk region. Keep every write inside its decorating chunk.
    static BlockPos vault(long seed,int rx,int rz){
        Random r=new Random(seed ^ rx*341873128712L ^ rz*132897987541L);
        return new BlockPos(rx*512+72+16*r.nextInt(24),12+r.nextInt(18),rz*512+72+16*r.nextInt(24));
    }
    static BlockPos vein(long seed,ChunkPos c){
        Random r=new Random(seed ^ c.x()*73428767L ^ c.z()*912931L ^ 0xCAFE);
        return r.nextInt(5)==0 ? c.getBlockAt(2+r.nextInt(11),-50+r.nextInt(38),2+r.nextInt(12)) : null;
    }
    static boolean ore(long seed,BlockPos p){
        var v=vein(seed,ChunkPos.containing(p));
        return v!=null && (v.equals(p)||v.east().equals(p));
    }
    static boolean pad(BlockGetter w,BlockPos p){
        if(w.getBlockState(p).getBlock()!=LODESTONE)return false;
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)
            if((i!=0||j!=0)&&w.getBlockState(p.offset(i,0,j)).getBlock()!=POLISHED_BLACKSTONE)return false;
        return true;
    }
    static Block missile(int y){
        return switch(y){case 1->REINFORCED_DEEPSLATE;case 2,3->QUARTZ_BLOCK;default->REDSTONE_BLOCK;};
    }
    static boolean loaded(BlockGetter w,BlockPos p){
        for(int i=1;i<=4;i++)if(w.getBlockState(p.above(i)).getBlock()!=missile(i))return false;
        return true;
    }
    static void observe(BlockGetter blocks,BlockPos q){
        var silent=Ashfall.state.silentSites;
        boolean intact=pad(blocks,q)&&loaded(blocks,q);
        if(intact?silent.remove(q.asLong()):silent.add(q.asLong()))Ashfall.save();
    }
    // Keep positions only, never chunk references or tickets. A save can happen
    // before a damaged silo unloads, even if no one scans it again.
    static final java.util.Set<BlockPos> openSites=new java.util.HashSet<>();
    public static void refresh(net.minecraft.server.level.ServerLevel w){
        if(Ashfall.state==null||w==null)return;
        for(var q:openSites){
            var chunk=w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4);
            if(chunk!=null)observe(chunk,q);
        }
    }
    // Check only the candidate chunk, without reading or loading its neighbours.
    public static void observeChunk(net.minecraft.world.level.chunk.LevelChunk chunk,boolean loaded){
        if(!(chunk.getLevel() instanceof net.minecraft.server.level.ServerLevel w)
                ||w.dimension()!=Level.OVERWORLD||!w.getServer().isSameThread())return;
        var pos=chunk.getPos();
        var q=vault(w.getSeed(),pos.x()>>5,pos.z()>>5);
        if(!pos.contains(q))return;
        if(loaded)openSites.add(q);
        else openSites.remove(q);
        if(Ashfall.state!=null)observe(chunk,q);
    }
    public static void generate(WorldGenLevel w,ChunkPos c){
        var v=vein(w.getSeed(),c);
        if(v!=null)for(var q:new BlockPos[]{v,v.east()})
            if(w.getBlockState(q).getBlock()==DEEPSLATE&&w.setBlock(q,DEEPSLATE_EMERALD_ORE.defaultBlockState(),2))deposits.add(q.asLong());
        var p=vault(w.getSeed(),c.x()>>5,c.z()>>5);
        if(!c.contains(p))return;
        for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++)for(int y=0;y<=7;y++){
            int edge=Math.max(Math.abs(x),Math.abs(z));
            Block b=edge==5||y==0||y==7 ? DEEPSLATE_TILES : AIR;
            if(y==6&&Math.abs(x)==4&&Math.abs(z)==4)b=SEA_LANTERN;
            if(y==0&&edge<=1)b=edge==0?LODESTONE:POLISHED_BLACKSTONE;
            if(y>0&&y<=4&&edge==0)b=missile(y);
            w.setBlock(p.offset(x,y,z),b.defaultBlockState(),2);
        }
    }
}
