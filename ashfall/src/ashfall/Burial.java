package ashfall;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import static ashfall.Ashfall.*;

// A persisted Minecraft terrain decision. Never reclassify a half-excavated save.
record Burial(int mode,Point outlet,int roof,int size) {
    static final int SEALED=1,VENT=2,BREAK=3;
    static int surface(ServerLevel w,int x,int z){
        int top=Math.min(w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z),
            w.getHeight(Heightmap.Types.OCEAN_FLOOR,x,z));
        // Leave tree trunks and buildings out of the depth of the soil cap.
        var pos=new BlockPos.MutableBlockPos();
        for(int y=top-1;y>=top-32&&y>=w.getMinY();y--){
            var s=w.getBlockState(pos.set(x,y,z));
            if(rock(s)||s.is(Blocks.BEDROCK))return y+1;
        }
        return top;
    }
    private static boolean rock(BlockState s){
        return s.is(BlockTags.BASE_STONE_OVERWORLD)||s.is(BlockTags.DIRT)||s.is(BlockTags.SAND)
            ||s.is(BlockTags.TERRACOTTA)||s.is(Blocks.GRAVEL)||s.is(Blocks.SANDSTONE)
            ||s.is(Blocks.COBBLESTONE)||s.is(Blocks.STONE_BRICKS)||s.is(Blocks.DEEPSLATE_BRICKS);
    }
    static Burial detect(ServerLevel w,Point source,Charge c){
        int top=surface(w,source.x(),source.z());
        if(top<=source.y()+1){
            int rim=rim(w,source.pos());
            if(rim-source.y()>8)return new Burial(VENT,new Point(source.x(),rim,source.z()),rim,Math.clamp(c.radius/4+2,6,24));
        }
        if(top-source.y()<4)return null;
        int size=Math.clamp(c.radius/4+2,6,24);
        int earth=0,solid=0;
        for(int y=source.y()+1;y<top;y++){
            var s=w.getBlockState(source.pos().atY(y));
            if(rock(s))earth++;
            if(s.isSolidRender())solid+=s.getBlock().getExplosionResistance()>=100?size*2:1;
        }
        if(earth<3)return null;
        Point above=new Point(source.x(),top,source.z());
        if(solid<size&&top-source.y()<=size){
            int lip=rim(w,source.pos(),2);
            if(lip-top>8)return new Burial(VENT,new Point(source.x(),lip,source.z()),lip,size);
            return new Burial(BREAK,above,top,size);
        }
        var vent=opening(w,source);
        if(vent!=null)return new Burial(VENT,vent,top,size);
        if(solid<2*size&&top-source.y()<=2*size)return new Burial(VENT,above,top,size);
        return new Burial(SEALED,source,top,size);
    }
    // A heightmap sees the bottom of a vertical shaft. Emit dust at its lip.
    private static int rim(ServerLevel w,BlockPos p){
        return rim(w,p,4);
    }
    private static int rim(ServerLevel w,BlockPos p,int distance){
        int[] heights=new int[4];
        int n=0;
        for(var dir:Direction.Plane.HORIZONTAL){
            var q=p.relative(dir,distance);
            if(w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4)==null)return p.getY();
            heights[n++]=surface(w,q.getX(),q.getZ());
        }
        Arrays.sort(heights);
        return Math.max(p.getY(),heights[1]);
    }
    // Follow connected cave air, including bends. Never generate chunks during a search.
    private static Point opening(ServerLevel w,Point at){
        var seen=new HashSet<Long>();
        var queue=new ArrayDeque<BlockPos>();
        queue.add(at.pos());
        seen.add(at.pos().asLong());
        while(!queue.isEmpty()&&seen.size()<12288){
            var p=queue.removeFirst();
            if(p.getY()>=surface(w,p.getX(),p.getZ()))return new Point(p.atY(rim(w,p)));
            for(var dir:Direction.values()){
                var q=p.relative(dir);
                if(Math.abs(q.getX()-at.x())>24||Math.abs(q.getZ()-at.z())>24
                    ||q.getY()<at.y()-4||q.getY()>at.y()+96||!w.isInWorldBounds(q)
                    ||!seen.add(q.asLong())||w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4)==null)continue;
                var s=w.getBlockState(q);
                if(s.isAir()||s.is(Blocks.LIGHT)||s.is(BlockTags.RAILS)||s.is(Blocks.TORCH))queue.add(q);
            }
        }
        return null;
    }
    int reach(Charge c){
        return mode==SEALED?size*3:mode==VENT?Math.min(c.margin(),size*10):c.margin();
    }
    int scar(Charge c){
        return mode==SEALED?0:mode==VENT?Math.min(size*2,c.devastation()):c.devastation();
    }
    void start(ServerLevel w,Point source,Charge c,long now){
        if(mode!=SEALED){
            Scour land=Scour.terrain(outlet,c,now);
            if(mode==VENT){
                land.radius=Math.min(land.radius,size*5);
                land.scorch=scar(c);
            }
            state.scars.add(land);
        }
        int range=mode==SEALED?Math.min(reach(c),roof-source.y()-1):reach(c);
        state.waves.add(new Shockwave(source,Math.min(range,size*3),now,range));
        if(mode!=SEALED)state.waves.add(new Shockwave(outlet,mode==VENT?size*5:c.waveRadius(),now));
        for(var p:w.players())if(p.distanceToSqr(source.center())<4096.*4096.){
            float gain=(float)(1/(1+p.position().distanceTo(source.center())/480));
            Sickness.sound(p,"rumble",gain);
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,net.minecraft.sounds.SoundSource.BLOCKS,
                p.getX(),p.getEyeY(),p.getZ(),gain*.5f,.55f,p.getRandom().nextLong()));
        }
        Effects.flash(w,outlet.center(),c,this);
        if(mode!=SEALED)Effects.buriedLight(w,source.center(),c);
    }
    private static boolean allowed(ServerLevel w,BlockPos q,BlockState s){
        return !s.isAir()&&s.getFluidState().isEmpty()&&s.getDestroySpeed(w,q)>=0
            &&s.getBlock().getExplosionResistance()<100&&!protectedAt(w,q,0)&&w.getWorldBorder().isWithinBounds(q);
    }
    private static void dislodge(ServerLevel w,BlockPos q,BlockState s,double x,double y,double z){
        var debris=FallingBlockEntity.fall(w,q,s);
        debris.setDeltaMovement(x,y,z);
        debris.setHurtsEntities(1f,6);
    }
    // Traverse concentric square rings, one column at a time. Store the cursor on Blast.
    boolean step(ServerLevel w,Blast blast){
        var source=blast.origin;
        int span=size*2,total=(2*span+1)*(2*span+1);
        long until=System.nanoTime()+3500000;
        int edits=0;
        for(int i=0;i<180&&blast.cursor<total&&edits<420;i++){
            if(i>0&&System.nanoTime()>until)break;
            int k=blast.cursor++;
            int r=(int)Math.ceil((Math.sqrt(k+1)-1)/2);
            int n=k-(2*r-1)*(2*r-1);
            int x=r==0?0:n<2*r?-r+n:n<4*r?r:n<6*r?5*r-n:-r;
            int z=r==0?0:n<2*r?-r:n<4*r?n-3*r:n<6*r?r:7*r-n;
            double d=Math.hypot(x,z);
            if(d>span)continue;
            int seed=Scour.speckle(x+source.x(),z+source.z());
            int h=(int)Math.sqrt(Math.max(0,size*size-d*d));
            var base=source.pos().offset(x,0,z);
            int top=surface(w,base.getX(),base.getZ());
            int upper=Math.min(top-4,base.getY()+h);
            // A pre-existing vertical vent reads as a low floor, not a hillside.
            if(mode==VENT&&top<=base.getY()+1&&Math.abs(base.getX()-outlet.x())<=2
                &&Math.abs(base.getZ()-outlet.z())<=2)upper=base.getY()+h;
            if(mode==BREAK&&d<size*.82)upper=Math.min(top+1,base.getY()+size*2);
            if(mode==VENT&&d<=2&&outlet.x()==source.x()&&outlet.z()==source.z()&&top>base.getY()+1)upper=Math.min(top,base.getY()+2*size);
            if(h>0){
                for(int y=base.getY()-h-(seed%3);y<=upper;y++){
                    var q=base.atY(y);
                    if(!w.isInWorldBounds(q))continue;
                    var s=w.getBlockState(q);
                    if(!allowed(w,q,s))continue;
                    boolean flying=mode==BREAK&&y==top-1&&seed%5==0&&blast.ejected<64;
                    if(flying&&rock(s)){
                        blast.ejected++;
                        dislodge(w,q,s,x*.08,1.1+(seed%13)*.06,z*.08);
                    }else BlastDrops.remove(w,q,s,3,false);
                    edits++;
                }
            }
            // Break exposed gallery supports beyond the cavity, below the surface.
            if(h==0&&seed%3==0){
                for(int dy=-5;dy<=6;dy++){
                    var q=base.above(dy);
                    if(!w.isInWorldBounds(q)||q.getY()>=top-3)continue;
                    var s=w.getBlockState(q);
                    if(!(s.is(BlockTags.LOGS)||s.is(BlockTags.PLANKS)||s.is(BlockTags.FENCES)
                        ||s.is(Blocks.STONE_BRICKS))||!allowed(w,q,s))continue;
                    if(w.getBlockState(q.north()).isAir()||w.getBlockState(q.west()).isAir()
                        ||w.getBlockState(q.east()).isAir()||w.getBlockState(q.south()).isAir()
                        ||w.getBlockState(q.below()).isAir()){
                        BlastDrops.remove(w,q,s,3,false);
                        edits++;
                    }
                }
            }
            // Drop roof blocks into the cavity and nearby tunnels. Leave containers to the loot path.
            if(seed%5==0&&blast.rubble<96){
                for(int dy=h>0?h+1:-8;dy<=size+4;dy++){
                    var q=base.above(dy);
                    if(!w.isInWorldBounds(q)||q.getY()>=top-3||!w.getBlockState(q.below()).isAir())continue;
                    var s=w.getBlockState(q);
                    if(!rock(s)||!allowed(w,q,s))continue;
                    dislodge(w,q,s,0,-.08,0);
                    blast.rubble++;
                    break;
                }
            }
            if(mode!=SEALED&&d<size*1.65){
                var q=base.atY(surface(w,base.getX(),base.getZ())-1);
                if(!w.isInWorldBounds(q))continue;
                var s=w.getBlockState(q);
                boolean crack=Math.abs(x+Math.round(2*Math.sin(z*.62)))<=1||Math.abs(z-x/2)<=1;
                if(rock(s)&&allowed(w,q,s)&&(crack||mode==VENT&&d<size*.65&&seed%3!=0)){
                    if(mode==VENT&&seed%7==0&&blast.ejected<48){
                        blast.ejected++;
                        dislodge(w,q,s,x*.04,.65,z*.04);
                    }
                    else BlastDrops.remove(w,q,s,3,false);
                }
            }
        }
        return blast.cursor>=total;
    }
}
