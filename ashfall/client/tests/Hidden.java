package ashfallfx.mixin;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(Window.class)
abstract class Hidden {
    @Inject(method="show",at=@At("HEAD"),cancellable=true)
    private void hidden(CallbackInfo ci){ci.cancel();}
}
