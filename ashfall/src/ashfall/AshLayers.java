package ashfall;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.Heightmap;
import static ashfall.Ashfall.*;

// Vanilla snow supplies collision and removal. Only registered layers get
// the companion's gray tint. The index is sparse and lives with the world.
public final class AshLayers {
    private static int index(BlockPos pos){
        return (pos.getY()<<8)|((pos.getZ()&15)<<4)|(pos.getX()&15);
    }
    public static boolean contains(ServerLevel w,BlockPos pos){
        if(state==null||w.dimension()!=Level.OVERWORLD)return false;
        var entries=state.ash.get(ChunkPos.containing(pos).pack());
        return entries!=null&&(entries.getOrDefault(index(pos)>>>3,0)&(1<<(pos.getX()&7)))!=0;
    }
    static ClientboundBlockEventPacket event(BlockPos p,boolean present){
        return new ClientboundBlockEventPacket(p.immutable(),Blocks.SNOW,213,present?1:0);
    }
    static void mark(ServerLevel w,BlockPos pos,boolean add){
        if(!add)state.ashActivity.remove(pos.asLong());
        var c=ChunkPos.containing(pos);
        int key=index(pos)>>>3, bit=1<<(pos.getX()&7);
        var entries=state.ash.computeIfAbsent(c.pack(),k->new HashMap<>());
        int old=entries.getOrDefault(key,0);
        int bits=add?old|bit:old&~bit;
        if(old==bits)return;
        if(bits==0)entries.remove(key);else entries.put(key,bits);
        if(entries.isEmpty())state.ash.remove(c.pack());
        save();
        var packet=event(pos,add);
        for(var player:w.getChunkSource().chunkMap.getPlayers(c,false))player.connection.send(packet);
    }
    public static void removed(ServerLevel w,BlockPos pos){
        if(contains(w,pos))mark(w,pos,false);
    }
    // Flatten legacy drifts before the chunk is sent. Iterate only marked snow.
    public static void flatten(ServerLevel w,net.minecraft.world.level.chunk.LevelChunk chunk){
        if(state==null||w.dimension()!=Level.OVERWORLD)return;
        var c=chunk.getPos();
        var entries=state.ash.get(c.pack());
        if(entries==null)return;
        var stale=new ArrayList<BlockPos>();
        entries.forEach((row,bits)->{
            for(int mask=bits;mask!=0;mask&=mask-1){
                int n=(row<<3)+Integer.numberOfTrailingZeros(mask);
                var pos=c.getBlockAt(n&15,n>>8,(n>>4)&15);
                var s=chunk.getBlockState(pos);
                if(!s.is(Blocks.SNOW))stale.add(pos);
                else if(s.getValue(SnowLayerBlock.LAYERS)>1)
                    w.setBlock(pos,Blocks.SNOW.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
            }
        });
        for(var pos:stale)mark(w,pos,false);
    }
    public static void sync(ServerGamePacketListenerImpl connection,ServerLevel w,ChunkPos c){
        if(state==null||w.dimension()!=Level.OVERWORLD)return;
        var entries=state.ash.get(c.pack());
        if(entries==null)return;
        // Restore eight ash flags at once on flat ground. Vanilla clients
        // ignore these snow events. No artificial entities or chunk tickets.
        entries.forEach((row,bits)->{
            int n=row<<3;
            var pos=c.getBlockAt(n&15,n>>8,(n>>4)&15);
            connection.send(new ClientboundBlockEventPacket(pos,Blocks.SNOW,214,bits));
        });
    }
    static final long HALF_LIFE=24000;
    static final int RANGE=3;
    static double airborne(ServerLevel w,Vec3 pos,int density){
        if(density==0||w.dimension()!=Level.OVERWORLD)return 0;
        var q=BlockPos.containing(pos);
        var chunk=w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4);
        if(chunk==null||chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,q.getX(),q.getZ())>=q.getY()+1)return 0;
        return density*(.01/36);
    }
    static double activity(long sample,long now){
        return (sample&63)*(.00065/36)*Math.pow(.5,Math.max(0,now-(sample>>6))/(double)HALF_LIFE);
    }
    static double deposits(ServerLevel w,Vec3 pos,long now){
        if(state.ashActivity.isEmpty()||w.dimension()!=Level.OVERWORLD)return 0;
        var origin=BlockPos.containing(pos);
        // Walk the packed eight-block rows. Empty rows need no per-block lookup.
        int xmin=origin.getX()-RANGE,xmax=origin.getX()+RANGE;
        int zmin=origin.getZ()-RANGE,zmax=origin.getZ()+RANGE;
        double sum=0;
        var eye=pos.add(0,.5,0);
        var q=new BlockPos.MutableBlockPos();
        for(int x=xmin&~7;x<=xmax;x+=8)for(int z=zmin;z<=zmax;z++){
            var rows=state.ash.get(ChunkPos.containing(q.set(x,origin.getY(),z)).pack());
            if(rows==null)continue;
            for(int y=origin.getY()-RANGE;y<=origin.getY()+RANGE;y++){
                int mask=rows.getOrDefault(index(q.set(x,y,z))>>>3,0);
                for(;mask!=0;mask&=mask-1){
                    int bx=x+Integer.numberOfTrailingZeros(mask);
                    if(bx<xmin||bx>xmax)continue;
                    q.set(bx,y,z);
                    var center=Vec3.atCenterOf(q).add(0,-.4375,0);
                    double d=pos.distanceToSqr(center);
                    if(d>=RANGE*RANGE)continue;
                    Long sample=state.ashActivity.get(q.asLong());
                    if(sample==null)continue;
                    var chunk=w.getChunkSource().getChunkNow(bx>>4,z>>4);
                    if(chunk==null||!chunk.getBlockState(q).is(Blocks.SNOW)||!Effects.sight(w,center,eye))continue;
                    sum+=activity(sample,now)*(1-d/(RANGE*RANGE))/(1+d);
                }
            }
        }
        return sum;
    }
    static double exposure(ServerLevel w,Vec3 pos,long now,int density){
        double dust=airborne(w,pos,density);
        double ground=deposits(w,pos,now);
        if(ground==0)return dust;
        return dust+ground*Shelter.transmission(w,BlockPos.containing(pos));
    }
    static double local(ServerLevel w,Vec3 pos,long now){
        return Shelter.reading(w,pos,now)+exposure(w,pos,now,Effects.ashCount(pos,now))+Water.carried(w,BlockPos.containing(pos),now);
    }
    // Sample exposed source blocks independently of snow. A roof prevents
    // fresh contamination but cannot clean a previously exposed source.
    static double water(ServerLevel w,BlockPos pos,long now){
        if(w.dimension()!=Level.OVERWORLD)return 0;
        var chunk=w.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null||!source(chunk.getBlockState(pos)))return 0;
        // Only follow an unbroken water column. Never reach through a roof.
        double rate=0;
        int top=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.getX(),pos.getZ());
        while(true){
            long sample=waterSample(pos);
            if(pos.getY()==top){
                if(sample==0||now-(sample>>6)>=20){
                    int density=Effects.ashCount(Vec3.atCenterOf(pos),now);
                    sample=wet(pos,now,density);
                }
                return Math.max(rate,activity(sample,now));
            }
            rate=Math.max(rate,activity(sample,now));
            pos=pos.above();
            if(pos.getY()>top||!source(chunk.getBlockState(pos)))return rate;
        }
    }
    // One map entry per 4 x 4 surface tile. Keep a separate clock for each
    // source so adjacent covered and uncovered water never share contamination.
    static long tile(BlockPos p){return BlockPos.asLong(p.getX()>>2,p.getY(),p.getZ()>>2);}
    static int slot(BlockPos p){return (p.getX()&3)|((p.getZ()&3)<<2);}
    static long waterSample(BlockPos pos){
        var cells=state.waterActivity.get(tile(pos));
        return cells==null?0:cells[slot(pos)];
    }
    static long wet(BlockPos pos,long now,int density){
        long old=waterSample(pos);
        if(density<=0||((old&63)==density&&now-(old>>6)<200))return old;
        long sample=(now<<6)|density;
        if(activity(old,now)>=activity(sample,now))return old;
        state.waterActivity.computeIfAbsent(tile(pos),k->new long[16])[slot(pos)]=sample;
        save();
        return sample;
    }
    static boolean expired(long[] cells,long now){
        for(long v:cells)if(v!=0&&now-(v>>6)<10*HALF_LIFE)return false;
        return true;
    }
    static boolean source(net.minecraft.world.level.block.state.BlockState s){
        return s.getFluidState().isSourceOfType(net.minecraft.tags.FluidTags.WATER);
    }
    public static void waterChanged(ServerLevel w,BlockPos pos,net.minecraft.world.level.block.state.BlockState next){
        if(state==null||w.dimension()!=Level.OVERWORLD||!w.getServer().isSameThread()||source(next))return;
        var cells=state.waterActivity.get(tile(pos));
        if(cells==null||cells[slot(pos)]==0)return;
        cells[slot(pos)]=0;
        if(Arrays.stream(cells).allMatch(v->v==0))state.waterActivity.remove(tile(pos));
        save();
    }
    static void rainOnWater(ServerLevel w,int x,int z,long now){
        var chunk=w.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)return;
        var pos=new BlockPos(x,chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z),z);
        if(source(chunk.getBlockState(pos)))water(w,pos,now);
    }
    static void contaminate(BlockPos pos,long now,int density){
        var records=state.ashActivity;
        if(density<=0)return;
        long sample=(now<<6)|Math.min(36,density);
        var old=records.get(pos.asLong());
        if(old==null||activity(old,now)<activity(sample,now)){
            records.put(pos.asLong(),sample);
            save();
        }
    }
    static boolean settle(ServerLevel w,int x,int z){
        return settle(w,x,z,w.getGameTime(),Effects.ashCount(new Vec3(x+.5,0,z+.5),w.getGameTime()));
    }
    static boolean settle(ServerLevel w,int x,int z,long now,int density){
        var chunk=w.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)return false;
        int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z);
        var base=new BlockPos(x,y,z);
        if(!w.isInWorldBounds(base)||!w.getWorldBorder().isWithinBounds(base)||protectedAt(w,base,0))return false;
        var surface=chunk.getBlockState(base);
        if(surface.is(Blocks.SNOW)){
            if(contains(w,base))contaminate(base,now,density);
            return false;
        }
        var pos=base.above();
        var snow=Blocks.SNOW.defaultBlockState();
        if(!w.isInWorldBounds(pos)||!surface.getFluidState().isEmpty()||surface.hasBlockEntity()
            ||!chunk.getBlockState(pos).isAir()||!snow.canSurvive(w,pos))return false;
        if(!w.setBlock(pos,snow,2))return false;
        mark(w,pos,true);
        contaminate(pos,now,density);
        return true;
    }
    static void tick(ServerLevel w,long now){
        // Retire sub-nanosievert traces, keeping the visible ash intact.
        if(now%HALF_LIFE==0&&state.ashActivity.values().removeIf(v->now-(v>>6)>=30*HALF_LIFE))save();
        if(now%HALF_LIFE==0&&state.waterActivity.values().removeIf(cells->expired(cells,now)))save();
        Wildlife.prune(now);
        if(w.players().isEmpty()||state.zones.weather(now).isEmpty())return;
        // Sample a moving square around players. No tickets or synchronous
        // generation, and the local plume controls both arrival and density.
        var players=w.players();
        int count=players.size();
        // Sweep a 161 x 161 square in 161 ticks for a stationary observer.
        for(var player:players){
            boolean near=false;
            for(var zone:state.zones.weather(now)){
                var center=zone.plume();
                double reach=zone.ashRange(zone.charge())+80;
                if(Math.abs((double)player.getBlockX()-center.x())<=reach
                    &&Math.abs((double)player.getBlockZ()-center.z())<=reach){near=true;break;}
            }
            if(!near)continue;
            int z=player.getBlockZ()+(int)(now%161)-80;
            for(int x=player.getBlockX()-80;x<=player.getBlockX()+80;x++)rainOnWater(w,x,z,now);
        }
        for(int i=0;i<Math.min(48,3*count);i++){
            var p=players.get((int)((now*48+i)%count));
            int x=p.getBlockX()+w.getRandom().nextInt(161)-80;
            int z=p.getBlockZ()+w.getRandom().nextInt(161)-80;
            int density=Effects.ashCount(new net.minecraft.world.phys.Vec3(x+.5,0,z+.5),now);
            if(density>0&&w.getRandom().nextInt(36)<density)settle(w,x,z,now,density);
        }
    }
}
