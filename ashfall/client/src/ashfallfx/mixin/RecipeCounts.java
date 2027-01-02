package ashfallfx.mixin;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.recipebook.GhostSlots;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GhostSlots.class)
abstract class RecipeCounts {
    @Unique private final Map<Slot,ItemStack> foundryCounts=new IdentityHashMap<>();

    @Inject(method="clear",at=@At("HEAD"))
    private void clearCounts(CallbackInfo ci){
        foundryCounts.clear();
    }

    @Inject(method="setInput",at=@At("RETURN"))
    private void rememberCount(Slot slot,ContextMap context,SlotDisplay display,CallbackInfo ci){
        foundryCounts.remove(slot);
        if(display instanceof SlotDisplay.ItemStackSlotDisplay icon){
            var stack=icon.stack().create();
            if(stack.getCount()>1)foundryCounts.put(slot,stack);
        }
    }

    // Vanilla decorates only the output. Add input counts after the ghost tint.
    @Inject(method="extractRenderState",at=@At("RETURN"))
    private void drawCounts(GuiGraphicsExtractor graphics,int left,int top,Minecraft mc,boolean large,CallbackInfo ci){
        for(var entry:foundryCounts.entrySet()){
            var slot=entry.getKey();
            graphics.itemDecorations(mc.font,entry.getValue(),left+slot.x,top+slot.y);
        }
    }
}
