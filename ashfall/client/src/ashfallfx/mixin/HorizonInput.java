package ashfallfx.mixin;

import ashfallfx.Horizon;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="net.minecraft.client.renderer.PostPass$TargetInput")
abstract class HorizonInput {
    @Shadow public abstract String samplerName();
    @Inject(method="texture",at=@At("HEAD"),cancellable=true)
    private void ashfallInput(CallbackInfoReturnable<GpuTextureView> ci){
        if(samplerName().equals("AshfallHorizon")&&Horizon.view()!=null){
            ci.setReturnValue(Horizon.view());
        }
    }
}
