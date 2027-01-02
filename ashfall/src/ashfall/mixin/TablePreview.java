package ashfall.mixin;

import ashfall.Table;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.world.item.crafting.*;

@Mixin(CraftingMenu.class)
abstract class TablePreview {
    // Vanilla repeats while the base item matches. Stop if the next load changes.
    @Inject(method="quickMoveStack",at=@At("RETURN"),cancellable=true)
    private void stopChangedBatch(Player player,int index,CallbackInfoReturnable<ItemStack> ci){
        var moved=ci.getReturnValue();
        if(index!=0||moved.isEmpty())return;
        var next=((CraftingMenu)(Object)this).getResultSlot().getItem();
        if(Table.changedBatch(moved,next))ci.setReturnValue(ItemStack.EMPTY);
    }

    @Inject(method="slotChangedCraftingGrid",at=@At("HEAD"),cancellable=true)
    private static void preview(AbstractContainerMenu menu,ServerLevel w,Player player,CraftingContainer grid,
                                ResultContainer result,RecipeHolder<CraftingRecipe> hint,CallbackInfo ci){
        if(!(menu instanceof CraftingMenu table)||!(player instanceof ServerPlayer p))return;
        var plan=Table.match(p,grid);
        ((Table.Output)table.getResultSlot()).foundryPlan(plan);
        if(plan==null)return;
        result.setRecipeUsed(null);
        result.setItem(0,plan.result());
        menu.setRemoteSlot(0,plan.result());
        p.connection.send(new ClientboundContainerSetSlotPacket(menu.containerId,menu.incrementStateId(),0,plan.result()));
        ci.cancel();
    }
}
