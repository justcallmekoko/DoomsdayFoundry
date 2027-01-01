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
    static void publish(Fallout zones){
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
        return zones!=null&&Effects.field(Vec3.atCenterOf(pos),level.getLevel().getGameTime(),zones)>Effects.TRACE;
    }
    public static void tick(LivingEntity e){
        if((e.tickCount+e.getId())%20!=0||!animal(e.getType())||!(e.level() instanceof ServerLevel w)
            ||w.dimension()!=Level.OVERWORLD||state==null||state.zones.isEmpty()||!e.isAlive()||e.isInvulnerable())return;
        double r=Shelter.hazard(w,e.position(),w.getGameTime());
        if(r>0)e.hurtServer(w,w.damageSources().magic(),(float)(.05+.95*Math.sqrt(r)));
    }
}
