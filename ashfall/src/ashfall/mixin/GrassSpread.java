package ashfall.mixin;

import ashfall.Wildlife;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.SpreadingSnowyBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SpreadingSnowyBlock.class)
abstract class GrassSpread {
    @Inject(method="canPropagate",at=@At("HEAD"),cancellable=true)
    private static void checkGrowth(BlockState state, LevelReader world, BlockPos pos, CallbackInfoReturnable<Boolean> ci){
        if(world instanceof Level level && Wildlife.suppress(level,pos))ci.setReturnValue(false);
    }
}
