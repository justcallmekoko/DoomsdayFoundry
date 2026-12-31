package ashfall.mixin;

import ashfall.Ashfall;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Consumable.class)
abstract class Medicine {
    // Only a completed drink reaches this point. Read the tag before the last item disappears.
    @Inject(method="onConsume",at=@At("HEAD"))
    private void drink(Level level,LivingEntity user,ItemStack stack,CallbackInfoReturnable<ItemStack> ci){
        if(user instanceof ServerPlayer p)Ashfall.consumeMedicine(p,stack);
    }
}
