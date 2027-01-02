package ashfall;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import static ashfall.Ashfall.*;

// A persistent outward sweep. Warm a bounded window of chunks without waiting on generation.
final class Scour {
    Point origin;
    int radius,chunk,column;
    boolean changedChunk,airborne;
    Integer scorch; // Absent on old saves and shockwave scans.
    long born;
    transient List<ChunkPos> order;
    // Retain partial chunks across a save so the regular sweep cannot dig twice.
    Map<Integer,BitSet> local;
    transient Map<ChunkPos,Integer> indices;
    Scour(Point p,int radius,long born){this.origin=p;this.radius=radius;this.born=born;}
    static Scour terrain(Point at,Charge charge,long born){
        var scan=new Scour(at,charge.fringe(),born);
        scan.scorch=charge.devastation();
        return scan;
    }
    List<ChunkPos> order(){
        if(order!=null)return order;
        order=new ArrayList<>();
        for(int x=(origin.x()-radius)>>4;x<=(origin.x()+radius)>>4;x++)
            for(int z=(origin.z()-radius)>>4;z<=(origin.z()+radius)>>4;z++){
                var c=new ChunkPos(x,z);
                if(distance(c)<=radius+12)order.add(c);
            }
        order.sort(Comparator.comparingDouble(this::distance));
        return order;
    }
    double distance(ChunkPos c){return Math.hypot(c.getMiddleBlockX()-origin.x(),c.getMiddleBlockZ()-origin.z());}
    void indexChunks(){
        if(indices!=null)return;
        indices=new HashMap<>();
        for(int i=0;i<order().size();i++)indices.put(order.get(i),i);
    }
    boolean visited(BlockPos q){
        indexChunks();
        int i=indices.getOrDefault(new ChunkPos(q.getX()>>4,q.getZ()>>4),-1);
        int n=(q.getZ()&15)*16+(q.getX()&15);
        return i>=0&&(i<chunk||i==chunk&&n<column||local!=null&&local.containsKey(i)&&local.get(i).get(n));
    }
    static final int EDIT_LIMIT=5200;
    transient int pauses;
    static boolean pressure(ServerLevel w){
        return w.getChunkSource().getLoadedChunksCount()>10000||w.getServer().getAverageTickTimeNanos()>45000000;
    }
    int nearby(ServerLevel w,double front,long until){
        int edits=0;
        if(scorch==null||front>radius+112)return 0;
        for(var p:w.players()){
            if(Math.abs(Math.hypot(p.getX()-origin.x(),p.getZ()-origin.z())-front)>124)continue;
            indexChunks();
            if(local==null)local=new HashMap<>();
            var center=p.chunkPosition();
            for(int ring=0;ring<=5;ring++)for(int dx=-ring;dx<=ring;dx++)for(int dz=-ring;dz<=ring;dz++){
                if(Math.max(Math.abs(dx),Math.abs(dz))!=ring)continue;
                var c=new ChunkPos(center.x()+dx,center.z()+dz);
                int index=indices.getOrDefault(c,-1);
                if(index<chunk||distance(c)>front+12||w.getChunkSource().getChunkNow(c.x(),c.z())==null)continue;
                if(System.nanoTime()>=until)return edits;
                var done=local.computeIfAbsent(index,k->new BitSet(256));
                for(int n=done.nextClearBit(index==chunk?column:0);n<256;n=done.nextClearBit(n+1)){
                    int x=c.getBlockX(n&15),z=c.getBlockZ(n>>4);
                    double a=x-origin.x(),b=z-origin.z();
                    if(a*a+b*b>front*front)continue;
                    int y=w.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1;
                    double h=y-origin.y();
                    if(a*a+b*b+h*h>front*front)continue;
                    int count=strip(w,x,z);
                    if(count>=0){done.set(n);edits+=count;}
                    if(edits>=EDIT_LIMIT||System.nanoTime()>=until)return edits;
                }
            }
        }
        return edits;
    }
    // Chunks are sorted by centre. Subtract a full half-diagonal so even
    // the nearest corner of the first unfinished chunk stays covered.
    int completedRadius(){
        return chunk>=order().size()?radius:Math.max(0,(int)distance(order.get(chunk))-12);
    }
    boolean step(ServerLevel w){
        boolean slow=radius>=512&&pressure(w);
        long until=System.nanoTime()+(slow?2500000L:6000000L);
        double front=(w.getGameTime()-born)*Shockwave.SPEED;
        int changes=nearby(w,front,until-2000000L);
        // Back off distant work before generation and lighting can outrun saves.
        // Keep the visible front moving and allow occasional progress under load.
        if(slow&&++pauses<4)return false;
        pauses=0;
        // Small lookahead, expiring tickets. Never load the entire radius at once.
        var source=w.getChunkSource();
        for(int i=chunk;i<Math.min(order().size(),chunk+(slow?1:4));i++){
            var ahead=order.get(i);
            if(distance(ahead)>front+64)break;
            if(w.getWorldBorder().isWithinBounds(ahead)&&source.getChunkNow(ahead.x(),ahead.z())==null)
                source.addTicketWithRadius(Effects.LOAD,ahead,0);
        }
        // Large stretches of ocean cost few edits but can enqueue thousands of
        // chunk loads and saves. Bound advances independently of the edit budget.
        int end=Math.min(order().size(),chunk+(slow?1:2));
        while(chunk<end&&changes<EDIT_LIMIT&&System.nanoTime()<until){
            var c=order.get(chunk);
            if(distance(c)+12>front)return false;
            if(!w.getWorldBorder().isWithinBounds(c)){chunk++;column=0;continue;}

            if(source.getChunkNow(c.x(),c.z())==null){
                source.addTicketWithRadius(Effects.LOAD,c,0);
                return false;
            }
            // Even protected terrain and peaks above the sweep can shelter later chunks.
            profile(w,c.x(),c.z());
            var done=local==null?null:local.get(chunk);
            while(column<256){
                int x=c.getBlockX(column&15),z=c.getBlockZ(column>>4);
                if(done==null||!done.get(column)){
                    if(airborne){
                        int top=w.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1;
                        if(origin.pos().distSqr(new BlockPos(x,top,z))>front*front)return false;
                    }
                    int edits=strip(w,x,z);
                    if(edits<0){
                        source.addTicketWithRadius(Effects.LOAD,missing,0);
                        return false;
                    }
                    changedChunk|=edits>0;
                    changes+=edits;
                }
                column++;
                if(changes>=EDIT_LIMIT||System.nanoTime()>until)return false;
            }
            if(scorch!=null&&(changedChunk||done!=null&&!done.isEmpty()))DistantTerrain.changed(c,w.getGameTime());
            changedChunk=false;
            if(local!=null)local.remove(chunk);
            column=0;
            chunk++;
        }
        return chunk>=order.size();
    }
    // Small coherent patches with an irregular edge. Coordinates also pin the
    // pattern across restarts, independently of the server tick budget.
    static int speckle(int x,int z){
        int h=x*0x1f1f1f1f+z*0x58f38ded;
        h=(h^(h>>>16))*0x45d9f3b;
        return (h^(h>>>16))&65535;
    }
    static Block surface(Block b,double heat,int patch){
        if(b==Blocks.SAND||b==Blocks.RED_SAND){
            if(heat>.50)return patch%4==0?Blocks.TINTED_GLASS:Blocks.GLASS;
            if(heat<=.26)return b;
            return b==Blocks.RED_SAND?Blocks.RED_SANDSTONE:Blocks.SANDSTONE;
        }
        if(heat>.78)return patch%5==0?Blocks.OBSIDIAN:Blocks.BLACKSTONE;
        if(heat>.55)return patch%3==0?Blocks.BASALT:Blocks.DEEPSLATE;
        if(heat>.31)return patch%3==0?Blocks.TUFF:Blocks.STONE;
        return patch%4==0?Blocks.GRAVEL:heat>.14?Blocks.COARSE_DIRT:Blocks.ROOTED_DIRT;
    }
    // Snapshot sixteen ground heights per chunk before the first surface edit.
    // Later columns and resumed jobs see the ridge even after its crest burns.
    short[][] heights;
    transient ChunkPos missing;
    transient int[][] shelter;
    int index(int cx,int cz){
        int x0=(origin.x()-radius)>>4,z0=(origin.z()-radius)>>4;
        int width=((origin.x()+radius)>>4)-x0+1;
        if(heights==null)heights=new short[width*(((origin.z()+radius)>>4)-z0+1)][];
        return (cz-z0)*width+cx-x0;
    }
    short[] profile(ServerLevel w,int cx,int cz){
        int index=index(cx,cz);
        if(heights[index]!=null)return heights[index];
        var terrain=w.getChunkSource().getChunkNow(cx,cz);
        if(terrain==null){
            missing=new ChunkPos(cx,cz);
            return null;
        }
        short[] samples=new short[16];
        var cursor=new BlockPos.MutableBlockPos();
        for(int n=0;n<16;n++){
            int x=(cx<<4)+(n&3)*4+2,z=(cz<<4)+(n>>2)*4+2;
            int top=terrain.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            samples[n]=Short.MIN_VALUE;
            // Skip treetops, water and thin roofs. Only substantial ground counts.
            for(int y=top;y>=Math.max(w.getMinY()+8,top-32);y--){
                var b=terrain.getBlockState(cursor.set(x,y,z));
                if(!b.isSolidRender()||canopy(b))continue;
                if(!terrain.getBlockState(cursor.set(x,y-4,z)).isSolidRender()
                    ||!terrain.getBlockState(cursor.set(x,y-8,z)).isSolidRender())continue;
                samples[n]=(short)y;
                break;
            }
        }
        return heights[index]=samples;
    }
    // Cache the highest protected elevation per four-block cell. A ridge
    // must clear the path by 12 blocks at three consecutive sample points.
    // Store only the source heights in saves. Rebuild these limits on demand.
    int cover(ServerLevel w,int x,int y,int z){
        int index=index(x>>4,z>>4);
        if(shelter==null)shelter=new int[heights.length][];
        if(shelter[index]==null)shelter[index]=new int[16];
        int cell=((z&15)>>2)*4+((x&15)>>2);
        int limit=shelter[index][cell];
        if(limit==0){
            int dx=(x&~3)+2-origin.x(),dz=(z&~3)+2-origin.z();
            int span=Math.max(Math.abs(dx),Math.abs(dz));
            int a=Integer.MIN_VALUE,b=a;
            int highest=w.getMinY()-1;
            // A world border can shrink after launch. Ignore the part of
            // the path outside it without requesting or caching empty terrain.
            boolean clipped=!w.getWorldBorder().isWithinBounds(origin.pos());
            for(int i=8;i<=span-4;i+=4){
                int sx=origin.x()+Math.floorDiv(dx*i,span);
                int sz=origin.z()+Math.floorDiv(dz*i,span);
                if(clipped&&!w.getWorldBorder().isWithinBounds(new ChunkPos(sx>>4,sz>>4)))continue;
                var h=profile(w,sx>>4,sz>>4);
                if(h==null)return -1;
                int crest=h[((sz&15)>>2)*4+((sx&15)>>2)];
                // Project this crest onto the target column. The lowest
                // of three adjacent projections bounds their shared shadow.
                int c=origin.y()+Math.floorDiv((crest-origin.y()-12)*span,i);
                highest=Math.max(highest,Math.min(a,Math.min(b,c)));
                a=b;
                b=c;
            }
            limit=highest-w.getMinY()+2; // zero denotes an uncached cell
            if(!clipped)shelter[index][cell]=limit;
        }
        return y-w.getMinY()+2<=limit?1:0;
    }
    // Measure shelter at the soil, even under a snow-covered tree.
    static boolean canopy(net.minecraft.world.level.block.state.BlockState s){
        return s.is(BlockTags.LEAVES)||s.is(BlockTags.LOGS)||s.is(Blocks.SNOW)
            ||s.is(Blocks.BEE_NEST)||s.is(Blocks.COCOA)||s.is(Blocks.VINE)
            ||s.is(Blocks.MUSHROOM_STEM)||s.is(Blocks.RED_MUSHROOM_BLOCK)||s.is(Blocks.BROWN_MUSHROOM_BLOCK);
    }
    static boolean aboveSoil(BlockState s){
        return canopy(s)||WindDamage.grass(s)||s.is(BlockTags.FLOWERS);
    }
    int ground(ServerLevel w,BlockPos top){
        if(!aboveSoil(w.getBlockState(top)))return top.getY();
        var cursor=top.mutable();
        for(int y=top.getY()-1;y>=Math.max(w.getMinY(),top.getY()-48);y--){
            var s=w.getBlockState(cursor.setY(y));
            if(!s.isAir()&&!aboveSoil(s))return y;
        }
        return top.getY();
    }
    // Stop at the foundation. Caves farther down do not undermine the wall.
    static int gapBelow(ServerLevel w,BlockPos at){
        var q=at.mutable();
        for(int i=1;i<=32&&at.getY()-i>=w.getMinY();i++){
            var s=w.getBlockState(q.setY(at.getY()-i));
            if(s.getCollisionShape(w,q).isEmpty())return q.getY();
            if(terrain(w,q,s)||s.getBlock().getExplosionResistance()>=100)break;
        }
        return Integer.MIN_VALUE;
    }
    // A 2x2 trunk and its horizontal branches are still vegetation. Require
    // construction next to a log or a straight run of three upright timbers.
    static boolean upright(BlockState s){
        return s.is(BlockTags.LOGS)&&s.getValueOrElse(
            net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS,
            Direction.Axis.Y)==Direction.Axis.Y;
    }
    static boolean vegetation(ServerLevel w,BlockPos q,BlockState s){
        if(!s.is(BlockTags.LOGS))return canopy(s);
        for(var dir:Direction.values()){
            var side=q.relative(dir);
            var c=w.getChunkSource().getChunkNow(side.getX()>>4,side.getZ()>>4);
            if(c==null)continue;
            var b=c.getBlockState(side);
            if(b.is(BlockTags.PLANKS)||b.is(BlockTags.STAIRS)||b.is(Blocks.STONE_BRICKS)
                ||Shockwave.glass(b))return false;
            if(!dir.getAxis().isHorizontal()||!upright(s)||!upright(b))continue;
            for(int offset:new int[]{-1,2}){
                var end=q.relative(dir,offset);
                var other=w.getChunkSource().getChunkNow(end.getX()>>4,end.getZ()>>4);
                if(other!=null&&upright(other.getBlockState(end)))return false;
            }
        }
        return true;
    }
    static double cost(ServerLevel w,BlockPos q,BlockState s){
        return Math.max(1,s.getBlock().getExplosionResistance())+Math.max(0,s.getDestroySpeed(w,q)-2);
    }
    // An already swept neighbour has paid for its upper floors. Otherwise
    // estimate the force reaching the beam through up to twelve overlying blocks.
    boolean holds(ServerLevel w,BlockPos q,BlockState s,int inner){
        double left=1+16*(1-Math.sqrt(origin.pos().distSqr(q))/inner)-cost(w,q,s);
        if(left<0||visited(q))return true;
        for(int i=1;i<=12;i++){
            var above=q.above(i);
            if(!w.isInWorldBounds(above))break;
            var cover=w.getBlockState(above);
            if(cover.isAir()||vegetation(w,above,cover)||cover.getCollisionShape(w,above).isEmpty())continue;
            left-=cost(w,above,cover);
            if(left<0)return true;
        }
        return false;
    }
    // A short continuous span can transfer support from a surviving wall.
    // Never request a neighbouring chunk to decide a roof's fate.
    boolean braced(ServerLevel w,BlockPos at,int inner){
        for(var dir:Direction.Plane.HORIZONTAL){
            var q=at;
            for(int i=1;i<=4;i++){
                var previous=q;
                q=q.relative(dir);
                if(!w.getWorldBorder().isWithinBounds(q))break;
                var c=w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4);
                // Unknown support must not cause an irreversible collapse.
                if(c==null)return true;
                var s=c.getBlockState(q);
                if(s.isAir()){
                    // Follow the descending course of a stair roof.
                    q=q.below();
                    s=c.getBlockState(q);
                    if(!s.is(BlockTags.STAIRS)&&!w.getBlockState(previous).is(BlockTags.STAIRS))break;
                }
                if(vegetation(w,q,s)||s.getCollisionShape(w,q).isEmpty()||!holds(w,q,s,inner))break;
                if(gapBelow(w,q)==Integer.MIN_VALUE)return true;
            }
        }
        return false;
    }
    // Exposed terracotta in a thin wall behaves like masonry. Keep broad
    // deposits in the terrain pass so badlands still receive a shallow scar.
    static boolean terrain(ServerLevel w,BlockPos q,BlockState s){
        if(s.is(BlockTags.TERRACOTTA)){
            // Require coverage on both axes. Height alone cannot distinguish
            // a tall cabin wall from a badlands deposit.
            int sides=0;
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                if(dx==0&&dz==0)continue;
                var side=q.offset(dx,0,dz);
                var c=w.getChunkSource().getChunkNow(side.getX()>>4,side.getZ()>>4);
                if(c!=null&&c.getBlockState(side).is(BlockTags.TERRACOTTA))sides++;
            }
            return sides>=7;
        }
        var b=s.getBlock();
        if(s.is(BlockTags.BASE_STONE_OVERWORLD)||s.is(BlockTags.DIRT)
            ||b==Blocks.CLAY||b==Blocks.CALCITE||b==Blocks.ICE||b==Blocks.PACKED_ICE)return true;
        return b==Blocks.STONE||b==Blocks.GRASS_BLOCK||b==Blocks.DIRT||b==Blocks.SAND||b==Blocks.GRAVEL||
            b==Blocks.DEEPSLATE||b==Blocks.RED_SAND||b==Blocks.SANDSTONE||
            b==Blocks.COARSE_DIRT||b==Blocks.PODZOL||b==Blocks.ROOTED_DIRT;
    }
    // Direct-mapped scratch space for overlapping rings. Never serialize or
    // retain chunk references. Each sample covers a one-block change in grade.
    transient long[] footingKeys;
    transient byte[] footingOffsets;
    transient long footingTick;
    int footing(ServerLevel w,BlockPos q){
        int slot=(q.getX()&31)+32*(q.getZ()&31);
        long key=q.asLong();
        if(footingOffsets[slot]!=0&&footingKeys[slot]==key)return footingOffsets[slot]-2;
        var c=w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4);
        // An unloaded column is not evidence of a foundation. Assuming one
        // here would carve a permanent grid into remote terrain.
        if(c==null)return 8;
        int offset=8;
        if(c.getHeight(Heightmap.Types.WORLD_SURFACE,q.getX(),q.getZ())>=q.getY()){
            for(int h=1;h>=-1;h--){
                var pos=q.above(h+1);
                var s=c.getBlockState(pos);
                if(s.isAir()||!s.getFluidState().isEmpty()||terrain(w,pos,s)||vegetation(w,pos,s)
                    ||s.getCollisionShape(w,pos).isEmpty())continue;
                var base=pos.below();
                if(!terrain(w,base,c.getBlockState(base)))continue;
                // A single piece of scorched ground is not a new wall.
                if((s.is(Blocks.BLACKSTONE)||s.is(Blocks.OBSIDIAN)||s.is(Blocks.BASALT)
                    ||s.is(Blocks.GLASS)||s.is(Blocks.TINTED_GLASS)||s.is(Blocks.RED_SANDSTONE))
                    &&c.getBlockState(pos.above()).isAir())continue;
                offset=h;
                break;
            }
        }
        footingKeys[slot]=key;
        footingOffsets[slot]=(byte)(offset+2);
        return offset;
    }
    int grade(ServerLevel w,BlockPos soil,int depth){
        if(depth<=1)return depth;
        if(footingKeys==null||footingTick!=w.getGameTime()){
            if(footingKeys==null){footingKeys=new long[1024];footingOffsets=new byte[1024];}
            else Arrays.fill(footingOffsets,(byte)0);
            footingTick=w.getGameTime();
        }
        var probe=soil.mutable();
        for(int r=1;r<=depth&&depth>1;r++){
            for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz+=Math.abs(dx)==r?1:2*r){
                int h=footing(w,probe.set(soil.getX()+dx,soil.getY(),soil.getZ()+dz));
                if(h<=1)depth=Math.min(depth,Math.max(1,r-h));
                if(depth==1)return 1;
            }
        }
        return depth;
    }
    int strip(ServerLevel w,int x,int z){
        int top=w.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1;
        var q=new BlockPos(x,top,z);
        if(!w.isInWorldBounds(q)||!w.getWorldBorder().isWithinBounds(q)||protectedAt(w,q,0))return 0;
        int y=ground(w,q);
        double d=Math.sqrt(origin.pos().distSqr(q.atY(y)));
        if(d>radius||y-origin.y()>120)return 0;
        if(profile(w,x>>4,z>>4)==null)return -1;
        int shield=cover(w,x,y,z);
        if(shield!=0)return shield<0?-1:0;
        int inner=scorch==null?radius:scorch;
        if(d>inner||inner==0)return WindDamage.apply(w,q,origin,(radius-d)/(radius-inner));
        int grain=speckle(x,z),patch=speckle(x>>2,z>>2);
        double heat=Math.clamp(1.-d/inner+(patch/65535.-.5)*.16+(grain/65535.-.5)*.07,0.,1.);
        int depth=1+(int)(heat*6);
        int n=0;
        Block soil=null;
        // Reserve actual log segments for any stump left in this column.
        List<BlockState> timber=null;
        int stump=0;
        int gap=Integer.MAX_VALUE;
        double force=1+16*(1-d/inner);
        for(int i=0;i<128&&depth>0;i++,q=q.below()){
            if(!w.isInWorldBounds(q))break;
            var s=w.getBlockState(q);
            var b=s.getBlock();
            if(s.isAir()||b==Blocks.LIGHT)continue;
            if(!s.getFluidState().isEmpty()||s.getDestroySpeed(w,q)<0||b.getExplosionResistance()>=100)break;
            boolean plant=vegetation(w,q,s);
            boolean trunk=plant&&s.is(BlockTags.LOGS);
            if(!terrain(w,q,s)){
                if(!plant&&!WindDamage.grass(s)&&!s.getCollisionShape(w,q).isEmpty()){
                    double cost=cost(w,q,s);
                    if(force<cost&&q.getY()<=gap){
                        gap=gapBelow(w,q);
                        if(gap==Integer.MIN_VALUE||braced(w,q,inner)){
                            // Scorch exposed grass under eaves without excavating the footing.
                            for(int j=1;j<=32&&q.getY()-j>=w.getMinY();j++){
                                var foot=q.below(j);
                                var below=w.getBlockState(foot);
                                if(below.isAir())continue;
                                if(WindDamage.grass(below)||below.is(BlockTags.FLOWERS)){
                                    if(BlastDrops.remove(w,foot,below,2))n++;
                                    continue;
                                }
                                if(below.is(Blocks.GRASS_BLOCK)&&w.setBlock(foot,
                                    surface(Blocks.DIRT,heat,patch).defaultBlockState(),2))n++;
                                break;
                            }
                            break;
                        }
                    }
                    force=Math.max(0,force-cost);
                }
            }else{
                if(soil==null){
                    soil=b;
                    depth=grade(w,q,depth);
                }
                depth--;
            }
            Block replacement=depth==0?surface(soil,heat,patch+grain%3):Blocks.AIR;
            // A scorched surface changes in place. Only excavated blocks become items.
            if(trunk){
                if(!w.setBlock(q,Blocks.AIR.defaultBlockState(),2))break;
                if(timber==null)timber=new ArrayList<>();
                timber.add(s);
                n++;
            }else if(replacement==Blocks.AIR){
                if(BlastDrops.remove(w,q,s,2))n++;
            }else if(w.setBlock(q,replacement.defaultBlockState(),2))n++;
            if(depth!=0)continue;
            if(timber!=null&&timber.size()>=2&&heat<.58&&grain%3!=0){
                for(int h=1;h<=Math.min(timber.size(),1+grain%3);h++){
                    if(!w.getBlockState(q.above(h)).isAir())break;
                    if(w.setBlock(q.above(h),Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState(),2)){stump++;n++;}
                }
            }else if(heat>.28&&heat<.76&&grain%257==0&&w.getBlockState(q.above()).isAir()
                    &&replacement!=Blocks.GLASS&&replacement!=Blocks.TINTED_GLASS){
                // Aged vanilla fire uses the world's normal fire rules.
                if(w.setBlock(q.above(),Blocks.FIRE.defaultBlockState().setValue(FireBlock.AGE,13),3))n++;
            }
        }
        if(timber!=null)for(int i=0;i<timber.size()-stump;i++)
            BlastDrops.collect(w,new BlockPos(x,top,z),new net.minecraft.world.item.ItemStack(timber.get(i).getBlock()));
        return n;
    }
}
