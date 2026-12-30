package ashfallfx.mixin;

import ashfallfx.Thermal;
import net.minecraft.client.renderer.GameRenderer;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class Composite {
    @Shadow @Final private CrossFrameResourcePool resourcePool;
    @Unique private final Matrix4f ashfallProjection=new Matrix4f();

    @Inject(method="renderLevel",at=@At("HEAD"))
    private void ashfallReset(CallbackInfo ci){ashfallfx.Horizon.reset();}

    @ModifyArg(method="renderLevel",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"),index=0)
    private Matrix4f capture(Matrix4f projection){
        ashfallProjection.set(projection);
        return projection;
    }
    @Inject(method="render3dHud",at=@At("HEAD"))
    private void compose(CallbackInfo ci){
        Thermal.draw((GameRenderer)(Object)this,resourcePool,ashfallProjection);
    }
}
