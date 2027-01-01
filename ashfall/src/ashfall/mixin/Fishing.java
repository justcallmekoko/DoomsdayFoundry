package ashfall.mixin;

import ashfall.Water;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

import net.minecraft.world.entity.projectile.FishingHook;

@Mixin(FishingHook.class)
abstract class Fishing {
    @ModifyArg(method="retrieve",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/item/ItemEntity;<init>(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V"),index=4)
    private ItemStack catchFish(ItemStack stack){
        var hook=(FishingHook)(Object)this;
        return hook.level() instanceof ServerLevel w?Water.catchItem(w,hook.blockPosition(),stack):stack;
    }
}
