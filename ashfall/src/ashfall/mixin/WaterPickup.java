package ashfall.mixin;

import ashfall.Water;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.LivingEntity;

@Mixin(LiquidBlock.class)
abstract class WaterPickup {
    @Inject(method="pickupBlock",at=@At("HEAD"),cancellable=true)
    private void collect(LivingEntity who,LevelAccessor level,BlockPos p,BlockState s,CallbackInfoReturnable<ItemStack> ci){
        if(level instanceof ServerLevel w&&s.is(Blocks.WATER)&&s.getFluidState().isSource()){
            var bucket=Water.scoop(w,p);
            if(!bucket.isEmpty())ci.setReturnValue(w.setBlock(p,Blocks.AIR.defaultBlockState(),11)?bucket:ItemStack.EMPTY);
        }
    }
}
