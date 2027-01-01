package ashfall.mixin;

import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
abstract class WorkshopUse {
    @Inject(method="useItemOn",at=@At("HEAD"),cancellable=true)
    private void workshop(ServerPlayer player,Level level,ItemStack held,InteractionHand hand,BlockHitResult hit,
                          CallbackInfoReturnable<InteractionResult> ci){
        if(hand==InteractionHand.MAIN_HAND&&ashfall.Ashfall.useWorkshop(player,hit,false))
            ci.setReturnValue(InteractionResult.SUCCESS);
    }
    // Let chests, doors, crafting tables and other interactive blocks act first.
    @Inject(method="useItemOn",at=@At("RETURN"),cancellable=true)
    private void placeKit(ServerPlayer player,Level level,ItemStack held,InteractionHand hand,BlockHitResult hit,
                          CallbackInfoReturnable<InteractionResult> ci){
        if(hand==InteractionHand.MAIN_HAND&&ci.getReturnValue()==InteractionResult.PASS
            &&ashfall.Ashfall.useWorkshop(player,hit,true))ci.setReturnValue(InteractionResult.SUCCESS);
    }
}
