package ashfall.mixin;

import ashfall.Wildlife;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Structures can place animals without checking SpawnPlacements.
@Mixin(WorldGenRegion.class)
abstract class GeneratedAnimals {
    @Inject(method="addFreshEntity",at=@At("HEAD"),cancellable=true)
    private void habitat(Entity entity,CallbackInfoReturnable<Boolean> ci){
        if(Wildlife.blocked(entity.getType(),(WorldGenRegion)(Object)this,
                EntitySpawnReason.CHUNK_GENERATION,entity.blockPosition()))ci.setReturnValue(false);
    }
}
