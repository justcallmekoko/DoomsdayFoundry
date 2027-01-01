package ashfall.mixin;

import ashfall.Wildlife;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({CropBlock.class, BambooStalkBlock.class, BambooSaplingBlock.class, CactusBlock.class,
        SugarCaneBlock.class, MushroomBlock.class, VineBlock.class, StemBlock.class,
        SaplingBlock.class, GrowingPlantHeadBlock.class})
abstract class CropGrowth {
    @Inject(method="randomTick",at=@At("HEAD"),cancellable=true)
    private void checkGrowth(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci){
        if(Wildlife.suppress(level,pos))ci.cancel();
    }
}
