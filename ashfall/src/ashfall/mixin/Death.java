package ashfall.mixin;

import ashfall.Ashfall;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class Death {
    @Inject(method="die",at=@At("HEAD"))
    private void clearDose(CallbackInfo ci){
        Ashfall.died((ServerPlayer)(Object)this);
    }
}
