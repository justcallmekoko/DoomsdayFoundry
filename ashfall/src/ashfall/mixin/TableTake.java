package ashfall.mixin;

import ashfall.Table;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ResultSlot.class)
abstract class TableTake implements Table.Output {
    @Shadow @Final private CraftingContainer craftSlots;
    @Shadow protected abstract void checkTakeAchievements(ItemStack stack);
    @Unique private Table.Plan foundryPending;
    @Override public void foundryPlan(Table.Plan plan){foundryPending=plan;}

    @Inject(method="onTake",at=@At("HEAD"),cancellable=true)
    private void take(Player player,ItemStack stack,CallbackInfo ci){
        if(foundryPending==null||!(player.containerMenu instanceof CraftingMenu table))return;
        var plan=foundryPending;
        foundryPending=null;
        checkTakeAchievements(stack);
        plan.consume(table,craftSlots);
        ci.cancel();
    }
}
