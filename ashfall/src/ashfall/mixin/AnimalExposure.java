package ashfall.mixin;

import ashfall.Wildlife;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class AnimalExposure {
    @Inject(method="baseTick",at=@At("TAIL"))
    private void exposure(CallbackInfo ci){
        Wildlife.tick((LivingEntity)(Object)this);
    }
}
