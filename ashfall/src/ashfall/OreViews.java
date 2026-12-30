package ashfall;

import ashfall.mixin.Shape;
import com.mojang.math.Transformation;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import static ashfall.Ashfall.state;
import static net.minecraft.world.level.block.Blocks.DEEPSLATE_EMERALD_ORE;

// Vanilla block states cannot distinguish uranium from emerald ore. Send a
// client-only shell for exposed, registered deposits. Never load chunks here.
final class OreViews {
    record Shell(Display.ItemDisplay display,Brightness light){
        int id(){return display.getId();}
        Shell relight(ServerPlayer p,Brightness value){
            if(light.equals(value))return this;
            ((Shape)display).ashfallLight(value);
            p.connection.send(new ClientboundSetEntityDataPacket(id(),display.getEntityData().getNonDefaultValues()));
            return new Shell(display,value);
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

    static void mined(BlockPos q){
        viewers.forEach((p,map)->{
            var shell=map.remove(q);
            if(shell!=null)remove(p,shell);
        });
    }

    static Brightness exposed(ServerLevel w,BlockPos q){
        if(!state.deposits.contains(q.asLong())||!w.getBlockState(q).is(DEEPSLATE_EMERALD_ORE))return null;
        int block=-1,sky=0;
        // Both vein cells and their six neighbors lie in the same chunk.
        for(var dir:Direction.values()){
            var n=q.relative(dir);
            if(w.getBlockState(n).isSolidRender())continue;
            block=Math.max(block,w.getBrightness(LightLayer.BLOCK,n));
            sky=Math.max(sky,w.getBrightness(LightLayer.SKY,n));
        }
        return block<0?null:new Brightness(block,sky);
    }

    static void refresh(ServerLevel w,ServerPlayer p){
        var current=viewers.computeIfAbsent(p,k->new HashMap<>());
        var next=new HashMap<BlockPos,Brightness>();
        var center=p.chunkPosition();
        if(p.getY()<28)for(int x=center.x()-3;x<=center.x()+3;x++)for(int z=center.z()-3;z<=center.z()+3;z++){
            var chunk=w.getChunkSource().getChunkNow(x,z);
            if(chunk==null)continue;
            var v=Sites.vein(w.getSeed(),chunk.getPos());
            if(v==null)continue;
            for(var q:List.of(v,v.east())){
                if(!q.closerToCenterThan(p.position(),40))continue;
                var light=exposed(w,q);
                if(light!=null)next.put(q,light);
            }
        }
        current.entrySet().removeIf(entry->{
            if(next.containsKey(entry.getKey()))return false;
            remove(p,entry.getValue());
            return true;
        });
        next.forEach((q,light)->current.compute(q,(key,shell)->
            shell==null?spawn(w,p,key,light):shell.relight(p,light)));
    }

    static Shell spawn(ServerLevel w,ServerPlayer p,BlockPos q,Brightness light){
        var display=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,w);
        display.getSlot(0).set(Workshop.make("uranium"));
        var shape=(Shape)display;
        shape.ashfallShape(new Transformation(null,null,new Vector3f(1.003f),null));
        shape.ashfallLight(light);
        var c=Vec3.atCenterOf(q);
        p.connection.send(new ClientboundAddEntityPacket(display.getId(),display.getUUID(),c.x,c.y,c.z,
            0,0,display.getType(),0,Vec3.ZERO,0));
        p.connection.send(new ClientboundSetEntityDataPacket(display.getId(),display.getEntityData().getNonDefaultValues()));
        return new Shell(display,light);
    }
}
