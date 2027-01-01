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
    Model(ServerLevel w){
        part(w,REDSTONE_BLOCK,.32f,.32f,.45f,-.45f);
        part(w,REDSTONE_BLOCK,.55f,.55f,.36f,-.81f);
        part(w,QUARTZ_BLOCK,.68f,.68f,1.65f,-2.46f);
        part(w,IRON_BLOCK,.73f,.73f,.35f,-2.81f);
        part(w,POLISHED_BLACKSTONE,1.38f,.12f,.68f,-2.83f);
        part(w,POLISHED_BLACKSTONE,.12f,1.38f,.68f,-2.83f);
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
        p.connection.send(new ClientboundRemoveEntitiesPacket(parts.stream().mapToInt(Entity::getId).toArray()));
    }
    static void finish(Flight f){
        var group=active.remove(f);
        if(group!=null)for(var model:group)if(model!=null)model.viewers.forEach(model::remove);
    }
    static void render(ServerLevel w,Flight f,int index,Vec3 head,Vec3 forward){
        var group=active.computeIfAbsent(f,k->new Model[f.targets().size()]);
        if(group[index]==null)group[index]=new Model(w);
        group[index].show(w,head,forward,false);
    }
    void show(ServerLevel w,Vec3 head,Vec3 forward,boolean parked){
        var m=this;
        m.viewers.removeIf(p->{
            if(!w.players().contains(p))return true;
            if(p.position().distanceToSqr(head)<240*240)return false;
            m.remove(p);
            return true;
        });
        float yaw=(float)Math.toDegrees(Math.atan2(-forward.x,forward.z));
        float pitch=(float)Math.toDegrees(Math.atan2(-forward.y,forward.horizontalDistance()));
        for(var p:w.players()){
            if(p.position().distanceToSqr(head)>=240*240)continue;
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
