package ashfall;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import static ashfall.Ashfall.*;

// One deposition opportunity per storm and column, independent of observers.
// A chunk records the last storm tick it processed, so cleared layers stay clear.
final class AshDrift {
    private static double random(int x,int z,int salt){
        return Scour.speckle(x+salt,z-31*salt)/65536.;
    }
    private static double patch(int x,int z,int salt){
        int i=x>>5,j=z>>4;
        double u=(x&31)/32.,v=(z&15)/16.;
        return (1-v)*((1-u)*random(i,j,salt)+u*random(i+1,j,salt))
            +v*((1-u)*random(i,j+1,salt)+u*random(i+1,j+1,salt));
    }
    record Storm(Zone zone,Point origin,int radius,int reach,long start,int duration,double intensity,int salt){
        Storm(Zone z,Charge c){
            this(z,z.plume(),z.radius(),z.ashRange(c),z.born()+(long)Math.ceil(140*c.slow),z.duration(c),
                z.air()!=null&&z.air().mode(c)==2?.35:1,Long.hashCode(z.born())^z.at().hashCode());
        }
        long end(){return start+duration+(reach+1)/2;}
        long sample(int x,int z){
            double dx=(double)x-origin.x(),dz=(double)z-origin.z();
            double distance=Math.hypot(dx,dz);
            if(reach<=0||distance>=reach)return 0;
            double f=(distance-.6*dx)/(.4*reach);
            if(f>=1)return 0;
            double edge=Math.clamp((f-.1)/.9,0.,1.);
            double strength=intensity*(1-edge*edge*(3-2*edge));
            if(random(x,z,salt)>=strength*(.10+.62*patch(x,z,salt^0x182ef)))return 0;
            double t=random(x,z,salt^0x24657);
            long arrival=start+(long)Math.ceil(Math.max(0,distance-radius)/2.);
            long tick=arrival+(long)(duration*t*t);
            return (tick<<6)|(long)Math.ceil(36*strength);
        }
    }

    static int apply(ServerLevel w,ChunkPos c,long now){
        var chunk=w.getChunkSource().getChunkNow(c.x(),c.z());
        if(chunk==null)return 0;
        long key=c.pack(),last=state.ashThrough.getOrDefault(key,Long.MIN_VALUE);
        if(last>=now)return 0;
        boolean legacy=last==Long.MIN_VALUE&&state.ash.containsKey(key);
        long through=last;
        int edits=0;
        for(var zone:state.zones){
            var storm=new Storm(zone,zone.charge());
            if(storm.reach==0||storm.end()<=last||now<storm.start)continue;
            double dx=(double)c.getMiddleBlockX()-storm.origin.x(),dz=(double)c.getMiddleBlockZ()-storm.origin.z();
            if(Math.hypot(dx,dz)-.6*dx>.4*storm.reach+20)continue;
            through=Math.max(through,Math.min(now,storm.end()));
            for(int j=0;j<256;j++){
                int x=c.getBlockX(j&15),z=c.getBlockZ(j>>4);
                long sample=storm.sample(x,z),tick=sample>>6;
                if(legacy){
                    // Old observer squares: reconcile only registered ash from this storm.
                    var pos=new BlockPos(x,chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z),z);
                    Long old=state.ashActivity.get(pos.asLong());
                    if(old!=null&&(old>>6)>=storm.start&&(old>>6)<=storm.end()
                        &&(sample==0||tick>now)&&AshLayers.contains(w,pos)
                        &&chunk.getBlockState(pos).is(Blocks.SNOW)&&!protectedAt(w,pos,0)){
                        if(w.setBlock(pos,Blocks.AIR.defaultBlockState(),2))edits++;
                    }
                }
                if(sample!=0&&tick>last&&tick<=now&&AshLayers.settle(w,x,z,tick,(int)(sample&63)))edits++;
            }
        }
        if(through!=last){state.ashThrough.put(key,through);save();}
        return edits;
    }

    static void tick(ServerLevel w,long now){
        var queue=state.ashWatch;
        int remaining=Math.min(16,queue.size()),edits=0;
        long deadline=System.nanoTime()+1500000L;
        while(remaining-->0&&edits<64&&System.nanoTime()<deadline){
            long key=queue.removeFirst();
            var c=ChunkPos.unpack(key);
            if(w.getChunkSource().getChunkNow(c.x(),c.z())==null||
                w.getChunkSource().chunkMap.getPlayers(c,false).isEmpty())continue;
            queue.add(key);
            if(state.zones.isEmpty())continue;
            int n=apply(w,c,now);
            if(n>0)DistantTerrain.changed(c,now);
            edits+=n;
        }
    }
}
