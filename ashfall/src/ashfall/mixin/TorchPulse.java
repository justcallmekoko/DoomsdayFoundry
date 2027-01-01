package ashfall.mixin;

import ashfall.Pulse;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RedstoneTorchBlock.class)
abstract class TorchPulse {
    @Inject(method="tick",at=@At("HEAD"),cancellable=true)
    private void hold(BlockState s,ServerLevel w,BlockPos pos,RandomSource random,CallbackInfo ci){
        if(Pulse.hold(w,pos,s))ci.cancel();
    }
}
