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

@Mixin(SimpleWaterloggedBlock.class)
interface WetPickup {
    @Inject(method="pickupBlock",at=@At("HEAD"),cancellable=true)
    private void drainWet(LivingEntity who,LevelAccessor level,BlockPos p,BlockState s,CallbackInfoReturnable<ItemStack> ci){
        if(level instanceof ServerLevel w&&s.getFluidState().isSourceOfType(net.minecraft.tags.FluidTags.WATER)){
            var bucket=Water.scoop(w,p);
            if(bucket.isEmpty())return;
            var dry=s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED,false);
            if(!w.setBlockAndUpdate(p,dry)){ci.setReturnValue(ItemStack.EMPTY);return;}
            if(!dry.canSurvive(w,p))w.destroyBlock(p,true);
            ci.setReturnValue(bucket);
        }
    }
}
