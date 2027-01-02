package ashfall;

import java.util.*;
import ashfall.mixin.*;
import com.mojang.math.Transformation;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import static net.minecraft.world.level.block.Blocks.*;
import static ashfall.Ashfall.Flight;

// Packet-only vanilla displays. No persistent entities and no chunk loading along the flight path.
final class Model {
    static final Map<Flight,Model[]> active=new IdentityHashMap<>();
    final List<Display> parts=new ArrayList<>();
    final Set<ServerPlayer> viewers=new HashSet<>();
    Model flame;
    Model(ServerLevel w){this(w,false);}
    Model(ServerLevel w,boolean burning){
        if(burning){
            // Crossed, animated fire planes around a full-bright core.
            fire(w,OCHRE_FROGLIGHT,.32f,.85f,0);
            fire(w,FIRE,.68f,1.85f,0);
            fire(w,FIRE,.46f,1.52f,.76f);
            return;
        }
        part(w,REDSTONE_BLOCK,.32f,.32f,.45f,-.45f);
        part(w,REDSTONE_BLOCK,.55f,.55f,.36f,-.81f);
        part(w,QUARTZ_BLOCK,.68f,.68f,1.65f,-2.46f);
        part(w,IRON_BLOCK,.73f,.73f,.35f,-2.81f);
        part(w,POLISHED_BLACKSTONE,1.38f,.12f,.68f,-2.83f);
        part(w,POLISHED_BLACKSTONE,.12f,1.38f,.68f,-2.83f);
    }
    void fire(ServerLevel w,Block block,float width,float length,float offset){
        var b=new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY,w);
        ((Skin)b).ashfallBlock(block.defaultBlockState());
        var shape=(Shape)b;
        shape.ashfallShape(new Transformation(new Vector3f(-width/2,-width/2,-offset),
            new org.joml.Quaternionf().rotateX(-(float)Math.PI/2),new Vector3f(width,length,width),null));
        shape.ashfallLight(new net.minecraft.util.Brightness(15,15));
        shape.ashfallSmooth(1);
        shape.ashfallRange(4);
        parts.add(b);
    }
    void part(ServerLevel w,Block block,float x,float y,float z,float offset){
        Display b;
        if(w.getServer().getServerResourcePack().isPresent()){
            var part=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,w);
            String key=switch(parts.size()){case 0,1->"nose";case 2->"body";case 3->"collar";default->"nozzle";};
            part.getSlot(0).set(Workshop.panel(key,block.asItem()));
            b=part;
        }else{
            var part=new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY,w);
            ((Skin)part).ashfallBlock(block.defaultBlockState());
            b=part;
        }
        var shape=(Shape)b;
        shape.ashfallShape(new Transformation(b instanceof Display.ItemDisplay?new Vector3f(0,0,offset+z/2):new Vector3f(-x/2,-y/2,offset),null,new Vector3f(x,y,z),null));
        shape.ashfallSmooth(1);
        shape.ashfallRange(4);
        parts.add(b);
    }
    void remove(ServerPlayer p){
        if(flame!=null&&flame.viewers.remove(p))flame.remove(p);
        p.connection.send(new ClientboundRemoveEntitiesPacket(parts.stream().mapToInt(Entity::getId).toArray()));
    }
    static void finish(Flight f){
        var group=active.remove(f);
        if(group!=null)for(var model:group)if(model!=null)model.viewers.forEach(model::remove);
    }
    static void render(ServerLevel w,Flight f,int index,Vec3 head,Vec3 forward,long age){
        var group=active.computeIfAbsent(f,k->new Model[f.targets().size()]);
        if(group[index]==null)group[index]=new Model(w);
        var m=group[index];
        m.show(w,head,forward,false);
        if(Exhaust.burn(f.duration(),age)>.4){
            if(m.flame==null)m.flame=new Model(w,true);
            m.flame.show(w,head.subtract(forward.scale(2.79)),forward,false,m.viewers);
        }else if(m.flame!=null){
            m.flame.viewers.forEach(m.flame::remove);
            m.flame=null;
        }
    }
    void show(ServerLevel w,Vec3 head,Vec3 forward,boolean parked){
        show(w,head,forward,parked,null);
    }
    void show(ServerLevel w,Vec3 head,Vec3 forward,boolean parked,Set<ServerPlayer> audience){
        var m=this;
        m.viewers.removeIf(p->{
            if(!w.players().contains(p))return true;
            if(audience!=null?audience.contains(p):p.position().distanceToSqr(head)<240*240)return false;
            m.remove(p);
            return true;
        });
        float yaw=(float)Math.toDegrees(Math.atan2(-forward.x,forward.z));
        float pitch=(float)Math.toDegrees(Math.atan2(-forward.y,forward.horizontalDistance()));
        for(var p:w.players()){
            if(audience!=null?!audience.contains(p):p.position().distanceToSqr(head)>=240*240)continue;
            boolean fresh=m.viewers.add(p);
            if(!fresh&&parked)continue;
            for(var b:m.parts){
                if(fresh){
                    p.connection.send(new ClientboundAddEntityPacket(b.getId(),b.getUUID(),head.x,head.y,head.z,pitch,yaw,b.getType(),0,Vec3.ZERO,yaw));
                    p.connection.send(new ClientboundSetEntityDataPacket(b.getId(),b.getEntityData().getNonDefaultValues()));
                }else p.connection.send(ClientboundTeleportEntityPacket.teleport(b.getId(),
                    new PositionMoveRotation(head,Vec3.ZERO,yaw,pitch),Set.of(),false));
            }
        }
    }
}
