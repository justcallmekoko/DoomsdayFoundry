package ashfall.mixin;

import ashfall.Ashfall;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.BoneMealItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BoneMealItem.class)
abstract class Fertilizer {
    @Inject(method="growCrop",at=@At("HEAD"),cancellable=true)
    private static void checkGrowth(ItemStack stack, Level level, BlockPos pos, CallbackInfoReturnable<Boolean> ci){
        if(Ashfall.irradiated(level,pos))ci.setReturnValue(false);
    }
}
