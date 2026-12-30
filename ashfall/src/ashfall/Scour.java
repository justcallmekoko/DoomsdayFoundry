package ashfall;
import java.util.*;
import net.minecraft.core.BlockPos;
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
    Integer scorch; // Absent on old saves and shockwave scans.
    long born;
    transient List<ChunkPos> order;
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
    boolean step(ServerLevel w){
        long until=System.nanoTime()+6000000L;
        double front=(w.getGameTime()-born)*Shockwave.SPEED;
        // Small lookahead, expiring tickets. Never load the entire radius at once.
        var source=w.getChunkSource();
        for(int i=chunk;i<Math.min(order().size(),chunk+12);i++){
            var ahead=order.get(i);
            if(distance(ahead)>front+64)break;
            if(w.getWorldBorder().isWithinBounds(ahead)&&source.getChunkNow(ahead.x(),ahead.z())==null)
                source.addTicketWithRadius(Effects.LOAD,ahead,0);
        }
        int changes=0;
        while(chunk<order().size()&&changes<5200){
            var c=order.get(chunk);
            if(distance(c)+12>front)return false;
            if(!w.getWorldBorder().isWithinBounds(c)){chunk++;column=0;continue;}

            if(source.getChunkNow(c.x(),c.z())==null){
                source.addTicketWithRadius(Effects.LOAD,c,0);
                return false;
            }
            while(column<256){
                int x=c.getBlockX(column&15),z=c.getBlockZ(column>>4);
                changes+=strip(w,x,z);
                column++;
                if(changes>=5200||System.nanoTime()>until)return false;
            }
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
    int strip(ServerLevel w,int x,int z){
        int top=w.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1;
        var q=new BlockPos(x,top,z);
        if(!w.isInWorldBounds(q)||!w.getWorldBorder().isWithinBounds(q)||protectedAt(w,q,0))return 0;
        double d=Math.sqrt(origin.pos().distSqr(q));
        if(d>radius||top-origin.y()>120)return 0;
        int inner=scorch==null?radius:scorch;
        if(d>inner||inner==0)return WindDamage.apply(w,q,origin,(radius-d)/(radius-inner));
        int grain=speckle(x,z),patch=speckle(x>>2,z>>2);
        double heat=Math.clamp(1.-d/inner+(patch/65535.-.5)*.16+(grain/65535.-.5)*.07,0.,1.);
        int depth=1+(int)(heat*6);
        int n=0;
        Block soil=null;
        int logs=0;
        for(int i=0;i<128&&depth>0;i++,q=q.below()){
            if(!w.isInWorldBounds(q))break;
            var s=w.getBlockState(q);
            var b=s.getBlock();
            if(s.isAir()||b==Blocks.LIGHT)continue;
            if(!s.getFluidState().isEmpty()||s.getDestroySpeed(w,q)<0||b.getExplosionResistance()>=100)break;
            if(s.is(BlockTags.LOGS))logs++;
            if(b==Blocks.STONE||b==Blocks.GRASS_BLOCK||b==Blocks.DIRT||b==Blocks.SAND||b==Blocks.GRAVEL||
                b==Blocks.DEEPSLATE||b==Blocks.RED_SAND||b==Blocks.TERRACOTTA||b==Blocks.SANDSTONE||
                b==Blocks.COARSE_DIRT||b==Blocks.PODZOL||b==Blocks.ROOTED_DIRT||i>=56){
                if(soil==null)soil=b;
                depth--;
            }
            Block replacement=depth==0?surface(soil,heat,patch+grain%3):Blocks.AIR;
            if(w.setBlock(q,replacement.defaultBlockState(),2))n++;
            if(depth!=0)continue;
            if(logs>=2&&heat<.58&&grain%3!=0){
                for(int h=1;h<=Math.min(logs,1+grain%3);h++){
                    if(!w.getBlockState(q.above(h)).isAir())break;
                    if(w.setBlock(q.above(h),Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState(),2))n++;
                }
            }else if(heat>.28&&heat<.76&&grain%257==0&&w.getBlockState(q.above()).isAir()
                    &&replacement!=Blocks.GLASS&&replacement!=Blocks.TINTED_GLASS){
                // Aged vanilla fire uses the world's normal fire rules.
                if(w.setBlock(q.above(),Blocks.FIRE.defaultBlockState().setValue(FireBlock.AGE,13),3))n++;
            }
        }
        return n;
    }
}
