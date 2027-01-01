package ashfall;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.Vec3;
import static ashfall.Ashfall.*;

public final class Wildlife {
    // World generation may run off-thread. Fallout rebuilds its grid from scratch
    // on each revision, so workers can safely read the last published grid.
    private static volatile Map<Long,List<Zone>> generation=Map.of();
    private static volatile List<Zone> storms=List.of();
    static void publish(Fallout zones){
        storms=zones==null?List.of():List.copyOf(zones);
        generation=zones==null?Map.of():zones.grid();
    }
    private static boolean animal(EntityType<?> type){
        var group=type.getCategory();
        return group.isFriendly()&&group!=MobCategory.MISC;
    }
    public static boolean blocked(EntityType<?> type,ServerLevelAccessor level,EntitySpawnReason reason,BlockPos pos){
        if((reason!=EntitySpawnReason.NATURAL&&reason!=EntitySpawnReason.CHUNK_GENERATION)
            ||!animal(type)||level.getLevel().dimension()!=Level.OVERWORLD)return false;
        if(level instanceof ServerLevel w)return irradiated(w,pos);
        var zones=generation.get(Fallout.key(pos.getX()>>9,pos.getZ()>>9));
        long now=level.getLevel().getGameTime();
        var v=Vec3.atCenterOf(pos);
        if(zones!=null&&Effects.field(v,now,zones)>Effects.TRACE)return true;
        return Effects.ashCount(v,now,storms)>0&&level.getHeight(
            net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.getX(),pos.getZ())<=pos.getY()+1;
    }
    // Animal dose is stored in mSv. Halve residual contamination once per game day.
    record Dose(double value,long tick){
        double at(long now){return value*Math.pow(.5,Math.max(0,now-tick)/(double)AshLayers.HALF_LIFE);}
    }
    static boolean tainted(Entity e,long now){
        var d=state.animalDose.get(e.getUUID());
        return d!=null&&d.at(now)>=1;
    }
    public static void removed(Entity e,Entity.RemovalReason reason){
        if(state!=null&&reason.shouldDestroy()&&e instanceof LivingEntity&&e.level() instanceof ServerLevel w
            &&w.getServer().isSameThread()&&state.animalDose.remove(e.getUUID())!=null)save();
    }
    static void prune(long now){
        if(now%AshLayers.HALF_LIFE==0&&state.animalDose.values().removeIf(d->d.at(now)<.0001))save();
    }
    // The original field always stops growth. Ash scales from partial to full
    // suppression between 1 and 100 mSv/h.
    public static boolean suppress(Level level,BlockPos pos){
        if(!(level instanceof ServerLevel w)||w.dimension()!=Level.OVERWORLD||state==null)return false;
        return suppressAt(w,pos,w.getGameTime());
    }
    static boolean suppressAt(ServerLevel w,BlockPos pos,long t){
        var v=Vec3.atCenterOf(pos);
        if(Shelter.hazard(w,v,t)>0)return true;
        double r=AshLayers.exposure(w,v,t,Effects.ashCount(v,t))+Water.irrigation(w,pos,t);
        if(r<=Effects.TRACE)return false;
        // A sapling can reach both the random tick and tree hooks in one
        // attempt. Use one roll per location per tick to avoid double penalties.
        long seed=pos.asLong()^(t*0x9e3779b97f4a7c15L);
        seed=(seed^(seed>>>30))*0xbf58476d1ce4e5b9L;
        seed=(seed^(seed>>>27))*0x94d049bb133111ebL;
        return (seed>>>11)*0x1.0p-53<r/(100*Effects.TRACE);
    }
    public static void tick(LivingEntity e){
        if((e.tickCount+e.getId())%20!=0||!animal(e.getType())||!(e.level() instanceof ServerLevel w)
            ||w.dimension()!=Level.OVERWORLD||state==null||!e.isAlive()||e.isInvulnerable())return;
        long now=w.getGameTime();
        double r=AshLayers.local(w,e.position(),now);
        if(r<=Effects.TRACE)return;
        var key=e.getUUID();
        var previous=state.animalDose.get(key);
        double dose=(previous==null?0:previous.at(now))+r*Sickness.MSV_PER_POINT;
        state.animalDose.put(key,new Dose(Math.min(12000,dose),now));
        save();
        double harm=.05+.95*Math.sqrt(Math.min(1,r));
        if(Shelter.hazard(w,e.position(),now)==0)harm=Math.min(harm,10*r);
        e.hurtServer(w,w.damageSources().magic(),(float)harm);
    }
}
