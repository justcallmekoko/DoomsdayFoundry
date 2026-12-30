package ashfallfx.mixin;

import ashfallfx.Horizon;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="com.seibel.distanthorizons.common.render.blaze.BlazeDhMetaRenderer",remap=false)
abstract class HorizonCapture {
    @Inject(method="copyToMcTexture",at=@At("RETURN"),require=0)
    private void ashfallDepth(@Coerce Object params,CallbackInfo ci){
        Horizon.capture(this,params);
    }
}
