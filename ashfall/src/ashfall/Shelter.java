package ashfall;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

// Gameplay shielding. Only geometry is cached. Re-evaluate the live field on each sample.
public final class Shelter {
    static final int LIMIT=8192;
    private static final Direction[] SIDES=Direction.values();
    private static final Map<Long,Room> rooms=new HashMap<>();
    private static final Map<Long,Set<Room>> watched=new HashMap<>();
    private static ServerLevel owner;
    private static int cachedCells;
    private static final LinkedHashSet<Room> recent=new LinkedHashSet<>();
    private static final Map<Long,Set<Room>> byChunk=new HashMap<>();
    static void clear(){
        rooms.clear();
        byChunk.clear();
        watched.clear();
        owner=null;
        cachedCells=0;
        recent.clear();
    }
    public static void changed(ServerLevel w,BlockPos p,BlockState old,BlockState next){
        if(owner!=w||old==null||!w.getServer().isSameThread())return;
        var affected=watched.get(SectionPos.asLong(p));
        if(affected!=null&&weight(old)!=weight(next))invalidate(affected);
    }
    private static void invalidate(Set<Room> affected){
        if(affected!=null)for(var room:List.copyOf(affected))room.remove();
    }
    public static void chunkChanged(ServerLevel w,long key){
        if(owner==w)invalidate(byChunk.get(key));
    }
    private static boolean exposed(LevelChunk chunk,BlockPos p){
        if(chunk==null)return true;
        int x=p.getX(),z=p.getZ();
        return p.getY()>=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z)
            ||p.getY()>=chunk.getHeight(Heightmap.Types.OCEAN_FLOOR,x,z);
    }
    private static int weight(BlockState s){
        if(s.isAir()||s.is(BlockTags.LEAVES))return 0;
        if(s.getBlock() instanceof DoorBlock||s.getBlock() instanceof TrapDoorBlock){
            if(s.getValue(BlockStateProperties.OPEN))return 0;
            return s.is(Blocks.IRON_DOOR)||s.is(Blocks.IRON_TRAPDOOR)?8:1;
        }
        if(!s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE,BlockPos.ZERO))return 0;
        if(s.is(Blocks.IRON_BLOCK)||s.getBlock().getExplosionResistance()>=100)return 8;
        if(s.getBlock().getExplosionResistance()>=5&&!s.is(BlockTags.PLANKS)&&!s.is(BlockTags.LOGS))return 4;
        return s.isSolidRender()&&!s.is(BlockTags.PLANKS)&&!s.is(BlockTags.LOGS)?2:1;
    }
    static double reading(ServerLevel w,Vec3 pos,long now){
        double raw=Effects.field(pos,now);
        if(raw==0||w.dimension()!=Level.OVERWORLD)return 0;
        var q=BlockPos.containing(pos);
        double result=raw*transmission(w,q);
        // The shell cannot screen fallout originating inside the same chamber.
        if(result<raw&&owner==w){
            var room=rooms.get(q.asLong());
            if(room!=null)for(var z:Ashfall.state.zones.local(pos)){
                if(z.burial()!=null&&(rooms.get(z.at().pos().asLong())==room
                    ||pos.distanceToSqr(z.at().center())<4*z.burial().size()*z.burial().size()
                        &&Effects.sight(w,z.at().center(),pos)))
                    result=Math.max(result,Effects.field(pos,now,List.of(z)));
            }
        }
        return result;
    }
    static double hazard(ServerLevel w,Vec3 pos,long now){
        double rate=reading(w,pos,now);
        return rate>Effects.TRACE?rate:0;
    }
    private static LevelChunk loaded(ServerLevel w,BlockPos p){
        return w.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
    }
    static double transmission(ServerLevel w,BlockPos p){
        if(!w.isInWorldBounds(p)||!w.getServer().isSameThread())return 1;
        LevelChunk chunk=loaded(w,p);
        if(chunk==null)return 1;
        // Grass spread and bone meal can target the solid soil below a plant.
        if(weight(chunk.getBlockState(p))>0)p=p.above();
        if(exposed(chunk,p))return 1;
        if(owner!=w){clear();owner=w;}
        Room room=rooms.get(p.asLong());
        // A newly capped shaft can change the heightmap many sections above the exit.
        if(room!=null&&room.exit!=null&&!exposed(loaded(w,room.exit),room.exit)){
            room.remove();
            room=null;
        }
        if(room==null){
            room=new Room();
            room.scan(w,p);
            room.chunks.replaceAll((k,v)->null); // Retain chunk keys without holding terrain in memory.
            cachedCells+=room.cells.size();
        }
        recent.addLast(room);
        while(cachedCells>65536||recent.size()>512)recent.getFirst().remove();
        if(room.strength>=8)return 0;
        if(room.strength>0)return Math.pow(.2,room.strength);
        // An open cave provides partial cover, even if its mouth is around a corner.
        int roof=0;
        for(int i=1;i<=24&&w.isInWorldBounds(p.above(i));i++)
            roof+=weight(chunk.getBlockState(p.above(i)));
        return 1./(1+roof*.1);
    }

    private static final class Room {
        int strength;
        BlockPos exit;
        final Set<Long> sections=new HashSet<>();
        final ArrayList<Long> cells=new ArrayList<>();
        void remove(){
            if(!recent.remove(this))return;
            cachedCells-=cells.size();
            for(long cell:cells)rooms.remove(cell,this);
            detach(watched,sections);
            detach(byChunk,chunks.keySet());
        }
        void detach(Map<Long,Set<Room>> index,Set<Long> keys){
            for(long key:keys){
                var set=index.get(key);
                set.remove(this);
                if(set.isEmpty())index.remove(key);
            }
        }
        void remember(BlockPos p){
            cells.add(p.asLong());
            rooms.put(p.asLong(),this);
        }
        final Map<Long,LevelChunk> chunks=new HashMap<>();
        private LevelChunk visit(ServerLevel w,BlockPos p){
            if(!w.isInWorldBounds(p))return null;
            long key=ChunkPos.containing(p).pack();
            if(!chunks.containsKey(key)){
                byChunk.computeIfAbsent(key,k->new HashSet<>()).add(this);
                chunks.put(key,loaded(w,p));
            }
            long section=SectionPos.asLong(p);
            if(sections.add(section))watched.computeIfAbsent(section,k->new HashSet<>()).add(this);
            return chunks.get(key);
        }
        // Visit air first, then successively weaker paths to the outside.
        // A partition inside the shell only matters if the far room leaks.
        void scan(ServerLevel w,BlockPos start){
            var queues=new ArrayList<ArrayDeque<BlockPos>>(8);
            for(int n=0;n<8;n++)queues.add(new ArrayDeque<>());
            var seen=new HashSet<Long>();
            queues.get(0).add(start);
            seen.add(start.asLong());
            remember(start);
            for(int cost=0;cost<8;cost++){
                var queue=queues.get(cost);
                while(!queue.isEmpty()){
                    var p=queue.removeFirst();
                    var chunk=visit(w,p);
                    if(exposed(chunk,p)){
                        exit=p;
                        strength=cost;
                        return;
                    }
                    for(var dir:SIDES){
                        var q=p.relative(dir);
                        long key=q.asLong();
                        if(!seen.add(key))continue;
                        var neighbor=visit(w,q);
                        if(neighbor==null){strength=cost;return;}
                        int next=cost+weight(neighbor.getBlockState(q));
                        if(next>=8)continue;
                        // The first visit is cheapest because the weight depends
                        // only on the destination block. Cache just this interior.
                        if(next==0){
                            if(cells.size()>=LIMIT)return;
                            remember(q);
                        }
                        if(seen.size()>4*LIMIT){strength=cost;return;}
                        queues.get(next).add(q);
                    }
                }
            }
            strength=8;
        }
    }
}
