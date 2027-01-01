package ashfall;

import ashfall.mixin.Shape;
import com.mojang.math.Transformation;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import static ashfall.Ashfall.state;


// Vanilla block states cannot distinguish uranium from emerald ore. Send a
// client-only shell for exposed, registered deposits. Never load chunks here.
final class OreViews {
    record Shell(Display.ItemDisplay display,Brightness light,String part,float yaw){
        int id(){return display.getId();}
        Shell relight(ServerPlayer p,Brightness value){
            if(light.equals(value))return this;
            ((Shape)display).ashfallLight(value);
            p.connection.send(new ClientboundSetEntityDataPacket(id(),display.getEntityData().getNonDefaultValues()));
            return new Shell(display,value,part,yaw);
        }
    }
    static final Map<ServerPlayer,Map<BlockPos,Shell>> viewers=new HashMap<>();

    static void tick(ServerLevel w){
        if(w.getServer().getServerResourcePack().isEmpty())return;
        viewers.keySet().removeIf(p->{
            if(w.players().contains(p)&&p.isAlive())return false;
            if(p.connection!=null)for(var shell:viewers.get(p).values())remove(p,shell);
            return true;
        });
        for(var p:w.players())if(p.isAlive())refresh(w,p);
    }

    static void remove(ServerPlayer p,Shell shell){
        p.connection.send(new ClientboundRemoveEntitiesPacket(shell.id()));
    }

    record Retiring(ServerPlayer viewer,Shell shell,long tick){}
    static final Deque<Retiring> retiring=new ArrayDeque<>();
    static void flush(long tick){
        while(!retiring.isEmpty()&&retiring.getFirst().tick()<=tick){
            var old=retiring.removeFirst();
            if(!old.viewer().hasDisconnected())remove(old.viewer(),old.shell());
        }
    }
    // Block updates normally wait for the next chunk broadcast. Send the replacement
    // first and let the client rebuild its mesh before retiring the ore display.
    static void mined(ServerLevel w,BlockPos q){
        var update=new ClientboundBlockUpdatePacket(w,q);
        viewers.forEach((p,map)->{
            var shell=map.remove(q);
            if(shell!=null){
                p.connection.send(update);
                retiring.addLast(new Retiring(p,shell,w.getGameTime()+2));
            }
        });
        var ore=ItemStackTemplate.fromNonEmptyStack(Workshop.make("uranium"));
        var c=Vec3.atCenterOf(q);
        w.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,DEEPSLATE.defaultBlockState()),
            c.x,c.y,c.z,40,.32,.32,.32,.14);
        w.sendParticles(new ItemParticleOption(ParticleTypes.ITEM,ore),
            c.x,c.y,c.z,24,.32,.32,.32,.15);
    }

    static Brightness exposed(ServerLevel w,BlockPos q){
        return !state.deposits.contains(q.asLong())||!w.getBlockState(q).is(DEEPSLATE_EMERALD_ORE)?null:lightAt(w,q);
    }
    static boolean loaded(ServerLevel w,BlockPos q){
        return w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4)!=null;
    }
    static Brightness lightAt(ServerLevel w,BlockPos q){
        int block=-1,sky=0;
        for(var dir:Direction.values()){
            var n=q.relative(dir);
            if(!loaded(w,n)||w.getBlockState(n).isSolidRender())continue;
            block=Math.max(block,w.getBrightness(LightLayer.BLOCK,n));
            sky=Math.max(sky,w.getBrightness(LightLayer.SKY,n));
        }
        return block<0?null:new Brightness(block,sky);
    }

    record Surface(String id,Brightness light,float yaw){}
    static void face(ServerLevel w,ServerPlayer p,Map<BlockPos,Surface> next,BlockPos q,Block expected,String id){
        if(!q.closerToCenterThan(p.position(),40)||!loaded(w,q)||!w.getBlockState(q).is(expected))return;
        var light=lightAt(w,q);
        if(light!=null)next.put(q,new Surface(id,light,expected==BLAST_FURNACE?
            w.getBlockState(q).getValue(net.minecraft.world.level.block.AbstractFurnaceBlock.FACING).toYRot():0));
    }
    static void pad(ServerLevel w,ServerPlayer p,Map<BlockPos,Surface> next,BlockPos q,boolean vault){
        if(!q.closerToCenterThan(p.position(),45)||!loaded(w,q)||!w.getBlockState(q).is(LODESTONE))return;
        face(w,p,next,q,LODESTONE,"pad");
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if(x!=0||z!=0)
            face(w,p,next,q.offset(x,0,z),POLISHED_BLACKSTONE,"deck");
        if(vault&&Sites.loaded(w,q))for(int h=1;h<=4;h++)
            face(w,p,next,q.above(h),Sites.missile(h),switch(h){
                case 1 -> "nozzle";case 2 -> "body";case 3 -> "collar";default -> "nose";
            });
    }
    static void refresh(ServerLevel w,ServerPlayer p){
        var current=viewers.computeIfAbsent(p,k->new HashMap<>());
        var next=new HashMap<BlockPos,Surface>();
        for(long pos:state.machines)face(w,p,next,BlockPos.of(pos),BLAST_FURNACE,"centrifuge");
        for(long pos:state.computers)face(w,p,next,BlockPos.of(pos),REDSTONE_BLOCK,"computer");
        for(long pos:state.pads)pad(w,p,next,BlockPos.of(pos),false);
        pad(w,p,next,Sites.vault(w.getSeed(),p.getBlockX()>>9,p.getBlockZ()>>9),true);
        var center=p.chunkPosition();
        if(p.getY()<28)for(int x=center.x()-3;x<=center.x()+3;x++)for(int z=center.z()-3;z<=center.z()+3;z++){
            var chunk=w.getChunkSource().getChunkNow(x,z);
            if(chunk==null)continue;
            var v=Sites.vein(w.getSeed(),chunk.getPos());
            if(v==null)continue;
            for(var q:List.of(v,v.east())){
                if(!q.closerToCenterThan(p.position(),40))continue;
                var light=exposed(w,q);
                if(light!=null)next.put(q,new Surface("vein",light,0));
            }
        }
        current.entrySet().removeIf(entry->{
            var wanted=next.get(entry.getKey());
            if(wanted!=null&&entry.getValue().part().equals(wanted.id())&&entry.getValue().yaw()==wanted.yaw())return false;
            remove(p,entry.getValue());
            return true;
        });
        next.forEach((q,surface)->current.compute(q,(key,shell)->
            shell==null?spawn(w,p,key,surface):shell.relight(p,surface.light())));
    }

    static Shell spawn(ServerLevel w,ServerPlayer p,BlockPos q,Surface surface){
        var light=surface.light();
        var display=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,w);
        String id=surface.id();
        display.getSlot(0).set(Workshop.models.containsKey(id)?Workshop.make(id):
            Workshop.panel(id,w.getBlockState(q).getBlock().asItem()));
        var shape=(Shape)display;
        shape.ashfallShape(new Transformation(null,null,new Vector3f(1.003f),null));
        shape.ashfallLight(light);
        var c=Vec3.atCenterOf(q);
        p.connection.send(new ClientboundAddEntityPacket(display.getId(),display.getUUID(),c.x,c.y,c.z,
            0,surface.yaw(),display.getType(),0,Vec3.ZERO,0));
        p.connection.send(new ClientboundSetEntityDataPacket(display.getId(),display.getEntityData().getNonDefaultValues()));
        return new Shell(display,light,id,surface.yaw());
    }
}
