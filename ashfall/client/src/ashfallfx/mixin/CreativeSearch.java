package ashfallfx.mixin;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.display.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativeSearch {
    @Shadow private EditBox searchBox;

    @Inject(method="refreshSearchResults",at=@At("TAIL"))
    private void foundrySearch(CallbackInfo ci){
        String query=searchBox.getValue().strip().toLowerCase(Locale.ROOT);
        var player=Minecraft.getInstance().player;
        if(player==null||query.isEmpty()||query.startsWith("#"))return;
        // Read the connected server's recipe stacks, including custom ingredients.
        var matches=new TreeMap<String,ItemStack>();
        for(var group:player.getRecipeBook().getCollections())for(var entry:group.getRecipes()){
            if((entry.id().index()>>>16)!=0xDF||!(entry.display() instanceof ShapedCraftingRecipeDisplay page))continue;
            foundryMatch(matches,page.result(),query);
            for(var slot:page.ingredients())foundryMatch(matches,slot,query);
        }
        if(matches.isEmpty())return;
        var menu=((CreativeModeInventoryScreen)(Object)this).getMenu();
        menu.items.addAll(matches.values());
        menu.scrollTo(0);
    }
    @Unique private static void foundryMatch(Map<String,ItemStack> matches,SlotDisplay slot,String query){
        if(!(slot instanceof SlotDisplay.ItemStackSlotDisplay icon))return;
        ItemStack item=icon.stack().create();
        var data=item.get(DataComponents.CUSTOM_DATA);
        var name=item.get(DataComponents.CUSTOM_NAME);
        if(data==null||name==null||!name.getString().startsWith("§bDoomsdayFoundry "))return;
        String key=data.copyTag().getStringOr("ashfall","");
        // Mining drops and spoiled meat never appear in table recipes.
        if(key.equals("crystal")){
            foundryDrop(matches,item,query,"uranium","Raw uranium",Items.DEEPSLATE_EMERALD_ORE);
            foundryDrop(matches,item,query,"tainted","Irradiated meat • unsafe",Items.ROTTEN_FLESH);
        }
        if(!key.isEmpty()&&(name.getString().toLowerCase(Locale.ROOT).contains(query)||key.equals(query)))
            matches.putIfAbsent(key,item.copyWithCount(1));
    }
    @Unique private static void foundryDrop(Map<String,ItemStack> matches,ItemStack base,String query,String id,String label,Item model){
        String name="§bDoomsdayFoundry §7/ §f"+label;
        if(matches.containsKey(id)||!name.toLowerCase(Locale.ROOT).contains(query))return;
        var stack=base.copyWithCount(1);
        stack.set(DataComponents.CUSTOM_NAME,Component.literal(name));
        stack.set(DataComponents.ITEM_MODEL,model.getDefaultInstance().get(DataComponents.ITEM_MODEL));
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.putString("ashfall",id));
        matches.put(id,stack);
    }
}
