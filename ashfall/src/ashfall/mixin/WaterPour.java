package ashfall.mixin;

import ashfall.Water;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

import net.minecraft.world.item.BucketItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

@Mixin(BucketItem.class)
abstract class WaterPour {
    @Inject(method="checkExtraContent",at=@At("RETURN"))
    private void poured(LivingEntity who,Level level,ItemStack stack,BlockPos p,CallbackInfo ci){
        if(level instanceof ServerLevel w)Water.pour(w,p,stack);
    }
}
