package ashfall.mixin;

import ashfall.Ashfall;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class Recovery {
    // Food checks eligibility before it spends saturation on regeneration.
    @Inject(method="canHealNaturally",at=@At("HEAD"),cancellable=true)
    private void blockFoodRegen(CallbackInfoReturnable<Boolean> ci){
        if((Object)this instanceof ServerPlayer p&&Ashfall.severeSickness(p))ci.setReturnValue(false);
    }
    // Regeneration and instant health also use the direct healing path.
    @Inject(method="heal",at=@At("HEAD"),cancellable=true)
    private void blockHealing(float amount,CallbackInfo ci){
        if(amount>0&&(Object)this instanceof ServerPlayer p&&Ashfall.severeSickness(p))ci.cancel();
    }
}
