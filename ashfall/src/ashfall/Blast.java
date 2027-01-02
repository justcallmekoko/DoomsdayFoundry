package ashfall;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import static ashfall.Ashfall.*;

final class Blast {
    static final int R=26;
    // Outside first: the line back to the source still crosses intact cover.
    static final List<BlockPos> offsets=new ArrayList<>();
    static {
        for(var p:BlockPos.betweenClosed(-R,-R,-R,R,R,R))
            if(p.distSqr(BlockPos.ZERO)<=R*R)offsets.add(p.immutable());
        offsets.sort(Comparator.comparingDouble(p->-p.distSqr(BlockPos.ZERO)));
    }
    // Packed outer-to-inner shells for larger craters. Preserve the old default cursor order.
    private static final Map<Integer,int[]> shells=new HashMap<>();
    static int[] shell(int radius){
        if(!shells.containsKey(radius))shells.clear();
        return shells.computeIfAbsent(radius,r->{
            int[] ends=new int[r*r+1];
            for(int x=-r;x<=r;x++)for(int y=-r;y<=r;y++)for(int z=-r;z<=r;z++){
                int d=x*x+y*y+z*z;
                if(d<=r*r)ends[d]++;
            }
            for(int i=ends.length-2;i>=0;i--)ends[i]+=ends[i+1];
            int[] out=new int[ends[0]];
            for(int x=-r;x<=r;x++)for(int y=-r;y<=r;y++)for(int z=-r;z<=r;z++){
                int d=x*x+y*y+z*z;
                if(d<=r*r)out[--ends[d]]=(x&255)<<16|(y&255)<<8|(z&255);
            }
            return out;
        });
    }
    Point origin;
    long crystals;
    int cursor,rubble,ejected;
    Burial burial;
    Blast(Point origin,long crystals){this.origin=origin;this.crystals=crystals;}

    static double cover(ServerLevel w,Vec3 from,Vec3 to,boolean optical){
        return cover(w,from,to,optical,false);
    }
    static double cover(ServerLevel w,Vec3 from,Vec3 to,boolean optical,boolean skipUnloaded){
        return trace(w,from,to,optical,skipUnloaded,0);
    }
    // Unknown cover is different from solid cover for deferred block hits.
    static double trace(ServerLevel w,Vec3 from,Vec3 to,boolean optical,boolean skipUnloaded,double unknown){
        return trace(w,from,to,optical,skipUnloaded,unknown,null);
    }
    static double trace(ServerLevel w,Vec3 from,Vec3 to,boolean optical,boolean skipUnloaded,double unknown,DeferredWave pending){
        var ray=to.subtract(from);
        int steps=(int)Math.ceil(ray.length());
        var cursor=pending==null?null:pending.cursor;
        if(cursor!=null&&cursor.block()!=BlockPos.containing(to).asLong())cursor=null;
        double mass=cursor==null?0:cursor.mass();
        for(int i=cursor==null?1:cursor.sample();i<steps;i++){
            var q=BlockPos.containing(from.add(ray.scale((double)i/steps)));
            if(w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4)==null){
                if(skipUnloaded)continue;
                if(pending!=null){
                    pending.cursor=new DeferredWave.Cursor(BlockPos.containing(to).asLong(),i,mass);
                    if(w.getGameTime()>=state.nextCoverTicket){
                        w.getChunkSource().addTicketWithRadius(Effects.LOAD,net.minecraft.world.level.ChunkPos.containing(q),0);
                        state.nextCoverTicket=w.getGameTime()+(Scour.pressure(w)?4:1);
                    }
                }
                return unknown;
            }
            var b=w.getBlockState(q);
            if(b.isAir()||b.getBlock()==Blocks.LIGHT)continue;
            if(optical){
                if(b.isSolidRender())return 0;
            }else{
                double resistance=b.getBlock().getExplosionResistance();
                mass+=!b.getFluidState().isEmpty()?0.6:resistance>=100?10:Math.min(1.5,resistance*.15+.28);
                if(mass>=11)return 0;
            }
        }
        return Math.max(0,1-Math.max(0,mass-3)/8);
    }
    void strike(ServerLevel w){
        strike(w,Charge.of(crystals));
    }
    void strike(ServerLevel w,Charge y){
        var center=origin.center();
        int h=origin.y()-Airburst.surface(w,origin);
        Airburst air=h>0?new Airburst(h):null;
        burial=air==null?Burial.detect(w,origin,y):null;
        state.zones.add(new Zone(origin,w.getGameTime(),crystals,air!=null&&air.mode(y)==2?.25:1,false,!y.compact,burial,air));
        Wildlife.publish(state.zones);
        if(burial!=null){
            state.blasts.add(this);
            burial.start(w,origin,y,w.getGameTime());
            return;
        }
        if(air!=null){
            air.start(w,origin,y,w.getGameTime());
            if(air.mode(y)!=3)state.blasts.add(this);
            Effects.flash(w,center,y);
            return;
        }
        state.scars.add(Scour.terrain(origin,y,w.getGameTime()));
        state.waves.add(new Shockwave(origin,y.waveRadius(),w.getGameTime(),y.margin()));
        state.blasts.add(this);
        Effects.flash(w,center,y);
    }
    boolean step(ServerLevel w){
        var center=origin.center();
        var y=Charge.of(crystals);
        if(!Effects.ready(w,origin,w.getGameTime(),y.chunks()))return false;
        if(burial!=null)return burial.step(w,this);
        int[] packed=y.radius==R?null:shell(y.radius);
        int count=packed==null?offsets.size():packed.length;
        int end=Math.min(count,cursor+(y.radius==R?1800:18000));
        long deadline=System.nanoTime()+4500000;
        int changed=0;
        while(cursor<end && changed<(y.radius==R?220:900)){
            if(y.radius!=R&&(cursor&127)==0&&System.nanoTime()>deadline)break;
            BlockPos d;
            if(packed==null)d=offsets.get(cursor++);
            else {
                int k=packed[cursor++];
                d=new BlockPos((byte)(k>>16),(byte)(k>>8),(byte)k);
            }
            var q=origin.pos().offset(d);
            if(protectedAt(w,q,0)||!w.isInWorldBounds(q)||!w.getWorldBorder().isWithinBounds(q))continue;
            var b=w.getBlockState(q);
            if(b.isAir()||b.getBlock()==Blocks.LIGHT||!b.getFluidState().isEmpty()||b.getDestroySpeed(w,q)<0)continue;
            double force=22*(1-Math.sqrt(d.distSqr(BlockPos.ZERO))/y.radius);
            if(force<=b.getBlock().getExplosionResistance())continue;
            force*=cover(w,center,Vec3.atCenterOf(q),false);
            if(force<=b.getBlock().getExplosionResistance())continue;
            if(BlastDrops.remove(w,q,b,3))changed++;
        }
        return cursor>=count;
    }
}
