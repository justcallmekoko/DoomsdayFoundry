package ashfall.mixin;

import ashfall.Wildlife;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SpawnPlacements.class)
abstract class AnimalSpawn {
    @Inject(method="checkSpawnRules",at=@At("HEAD"),cancellable=true)
    private static void habitat(EntityType<?> type,ServerLevelAccessor level,EntitySpawnReason reason,
            BlockPos pos,RandomSource random,CallbackInfoReturnable<Boolean> ci){
        if(Wildlife.blocked(type,level,reason,pos))ci.setReturnValue(false);
    }
}
