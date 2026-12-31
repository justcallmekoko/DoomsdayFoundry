package ashfallfx.mixin;

import ashfallfx.AshTint;
import com.mojang.blaze3d.vertex.QuadInstance;
import net.minecraft.client.renderer.block.*;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(ModelBlockRenderer.class)
abstract class AshColor {
    @Redirect(method="putQuadWithTint",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/QuadInstance;setColor(I)V"))
    private void tint(QuadInstance quad,int color,BlockQuadOutput output,float x,float y,float z,
                      BlockAndTintGetter view,BlockState state,BlockPos pos,BakedQuad model){
        if(state.is(Blocks.SNOW)&&AshTint.contains(pos)){
            int shade=115+Math.floorMod(31*pos.getX()+17*pos.getZ(),24);
            color=0xff000000|shade<<16|shade<<8|(shade+2);
        }
        quad.setColor(color);
    }
}
