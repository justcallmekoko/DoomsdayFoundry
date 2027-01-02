package ashfall;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.*;
import net.minecraft.world.level.Level;

import static ashfall.Workshop.*;

// Vanilla display IDs are dense, zero-based indices. These are session-only
// display entries, never saved recipe unlocks or recipe manager indices.
public final class Book {
    private Book(){}
    static final int BASE=0xDF0000;
    private static final Map<ServerPlayer,BitSet> available=new WeakHashMap<>();
    record Page(String name,Map<Object,Integer> costs,List<ItemStack> layout,RecipeDisplay display,RecipeBookCategory category){
        boolean ready(Map<Object,Integer> counts){
            for(var e:costs.entrySet())if(counts.getOrDefault(e.getKey(),0)<e.getValue())return false;
            return true;
        }
    }
    private static SlotDisplay icon(ItemStack stack){
        return stack.isEmpty()?SlotDisplay.Empty.INSTANCE:
            new SlotDisplay.ItemStackSlotDisplay(ItemStackTemplate.fromNonEmptyStack(stack));
    }
    static List<ItemStack> layout(String name,Map<Object,Integer> costs){
        if(Table.armor.containsKey(name))return Table.pattern(name);
        var slots=new ArrayList<>(Collections.nCopies(9,ItemStack.EMPTY));
        // Characters index the ingredients in Workshop declaration order.
        String shape=switch(name){
            case "purifier"->"aca"+"bdb"+"dac";
            case "antirad"->"b b"+"dcd"+" a ";
            case "counter"->"aba"+"bcb"+"aba";
            case "receiver"->" b "+"cac"+" b ";
            case "centrifuge"->"aca"+"bdb"+"aca";
            case "warhead"->costs.get("crystal")==3?"cac"+"aba"+"ccc":"cbc"+" a "+"ccc";
            case "engine"->"aba"+"cbc"+"aba";
            case "frame"->"aca"+"cbc"+"aca";
            case "guidance"->"abc"+"abc"+"abc";
            case "rocket","purify"->"   "+"abc"+"   ";
            case "missile","load"->"   "+"ab "+"   ";
            case "icbm"->" c "+"bab"+"   ";
            case "mirv"->"bab"+"cdc"+"   ";
            case "computer"->"ccc"+"bab"+"ddd";
            case "pad"->"ccc"+"cbc"+"cac";
            default->throw new IllegalArgumentException(name);
        };
        var keys=List.copyOf(costs.keySet());
        var used=new HashMap<Object,Integer>();
        for(int i=0;i<9;i++){
            if(shape.charAt(i)==' ')continue;
            Object key=keys.get(shape.charAt(i)-'a');
            used.merge(key,1,Integer::sum);
            ItemStack stack;
            if(key.equals("untreated")){
                stack=new ItemStack(Items.WATER_BUCKET);
                stack.set(DataComponents.CUSTOM_NAME,Component.literal("§eUntreated water bucket"));
            }else stack=key instanceof String tag?make(tag):new ItemStack((Item)key);
            slots.set(i,stack);
        }
        if(!used.equals(costs))throw new IllegalStateException("Invalid table layout "+name);
        return slots;
    }
    private static List<Page> pages(){
        var all=new LinkedHashMap<>(recipes);
        all.remove("crystal"); // Timed machine batch, never a table recipe.
        var charge=new LinkedHashMap<>(all.get("warhead"));
        charge.put("crystal",1);
        all.put("warhead",charge);
        var filter=new LinkedHashMap<Object,Integer>();
        filter.put("purifier",1);
        filter.put("untreated",1);
        filter.put(Items.CHARCOAL,1);
        all.put("purify",filter);
        var load=new LinkedHashMap<Object,Integer>();
        load.put("warhead",1);
        load.put("crystal",1);
        all.put("load",load);
        var list=new ArrayList<Page>();
        all.forEach((name,costs)->{
            var inputs=layout(name,costs);
            var output=switch(name){
                case "load"->make("warhead");
                case "purify"->new ItemStack(Items.WATER_BUCKET);
                default->make(name);
            };
            if(name.equals("load")||name.equals("purify"))
                output.set(DataComponents.CUSTOM_NAME,Component.literal(name.equals("load")?
                    "DoomsdayFoundry / Add to warhead":"DoomsdayFoundry / Purify water"));
            var display=new ShapedCraftingRecipeDisplay(3,3,inputs.stream().map(Book::icon).toList(),
                icon(output),new SlotDisplay.ItemSlotDisplay(Items.CRAFTING_TABLE));
            list.add(new Page(name,costs,inputs,display,Table.armor.containsKey(name)
                ?RecipeBookCategories.CRAFTING_EQUIPMENT:RecipeBookCategories.CRAFTING_MISC));
        });
        return List.copyOf(list);
    }
    static final List<Page> PAGES=pages();
    static Map<Object,Integer> counts(ServerPlayer p,CraftingMenu menu){
        var counts=new HashMap<Object,Integer>();
        for(int i=0;i<36;i++)add(counts,p.getInventory().getItem(i));
        if(menu!=null)for(var slot:menu.getInputGridSlots())add(counts,slot.getItem());
        return counts;
    }
    private static void add(Map<Object,Integer> counts,ItemStack stack){
        if(!stack.isEmpty())counts.merge(Table.key(stack),stack.getCount(),Integer::sum);
    }
    private static boolean allowed(ServerPlayer p){
        return p.level().dimension()==Level.OVERWORLD&&p.mayBuild()&&!p.isSpectator()&&p.isAlive();
    }
    public static void sync(ServerPlayer p,boolean reset){
        var menu=p.containerMenu instanceof CraftingMenu m?m:null;
        if(!reset&&menu==null)return;
        var previous=reset?null:available.get(p);
        var now=new BitSet(PAGES.size());
        boolean enabled=allowed(p)&&(menu==null||menu.getCarried().isEmpty());
        var counts=enabled?counts(p,menu):Map.<Object,Integer>of();
        var changes=new ArrayList<ClientboundRecipeBookAddPacket.Entry>();
        for(int i=0;i<PAGES.size();i++){
            var page=PAGES.get(i);
            boolean ready=page.ready(counts);
            if(ready)now.set(i);
            if(previous!=null&&previous.get(i)==ready)continue;
            // The vanilla inventory matcher ignores custom names and cannot
            // distinguish our component tags. Publish the server's decision.
            var entry=new RecipeDisplayEntry(new RecipeDisplayId(BASE+i),page.display,OptionalInt.empty(),
                page.category,ready?Optional.of(List.of()):Optional.empty());
            changes.add(new ClientboundRecipeBookAddPacket.Entry(entry,false,false));
        }
        if(!changes.isEmpty()){
            available.put(p,now);
            p.connection.send(new ClientboundRecipeBookAddPacket(changes,false));
        }
    }

    // The first nine cells are the table. The other 36 are storage and hotbar.
    // Work on copies so a full inventory or missing component cannot drop items.
    static List<ItemStack> snapshot(ServerPlayer p,CraftingMenu menu){
        var slots=new ArrayList<ItemStack>(45);
        for(var slot:menu.getInputGridSlots())slots.add(slot.getItem().copy());
        for(int i=0;i<36;i++)slots.add(p.getInventory().getItem(i).copy());
        return slots;
    }
    private static int move(ItemStack from,List<ItemStack> to,int index,int limit){
        var target=to.get(index);
        if(!target.isEmpty()&&!ItemStack.isSameItemSameComponents(from,target))return 0;
        int n=Math.min(Math.min(limit,from.getCount()),from.getMaxStackSize()-target.getCount());
        if(n<=0)return 0;
        if(target.isEmpty())to.set(index,from.copyWithCount(n));
        else target.grow(n);
        from.shrink(n);
        return n;
    }
    static List<ItemStack> arrange(List<ItemStack> before,Page page,int batches){
        var source=before.stream().map(ItemStack::copy).toList();
        var after=new ArrayList<>(Collections.nCopies(45,ItemStack.EMPTY));
        for(int i=0;i<9;i++){
            var want=page.layout.get(i);
            if(want.isEmpty())continue;
            Object key=want.getItem()==Items.WATER_BUCKET?"untreated":Table.key(want);
            int n=batches;
            if(n>want.getMaxStackSize())return null;
            for(var stack:source){
                if(stack.isEmpty()||!key.equals(Table.key(stack)))continue;
                n-=move(stack,after,i,n);
                if(n==0)break;
            }
            if(n!=0)return null;
        }
        return returnSpare(source,after);
    }
    static List<ItemStack> returnSpare(List<ItemStack> source,List<ItemStack> after){
        for(int i=9;i<45;i++)after.set(i,source.get(i));
        for(int i=0;i<9;i++){
            var rest=source.get(i);
            for(int pass=0;pass<2&&!rest.isEmpty();pass++)for(int j=9;j<45&&!rest.isEmpty();j++)
                if(after.get(j).isEmpty()==(pass==1))move(rest,after,j,rest.getCount());
            if(!rest.isEmpty())return null;
        }
        return after;
    }
    static List<Component> missing(Page page,Map<Object,Integer> counts){
        List<Component> lines=new ArrayList<>();
        page.costs.forEach((key,count)->{
            int need=count-counts.getOrDefault(key,0);
            if(need<=0)return;
            Component name=key instanceof Item item?new ItemStack(item).getHoverName():
                Component.literal(key.equals("untreated")?"Untreated water bucket":label((String)key));
            lines.add(Component.literal("Missing "+need+" × ").append(name).withColor(0xffaa55));
        });
        return lines;
    }
    static RecipeDisplay hint(Page page,List<Component> lines){
        if(lines.isEmpty()||!(page.display instanceof ShapedCraftingRecipeDisplay shape)
            ||!(shape.result() instanceof SlotDisplay.ItemStackSlotDisplay icon))return page.display;
        var result=icon.stack().create();
        result.set(DataComponents.LORE,new net.minecraft.world.item.component.ItemLore(lines));
        return new ShapedCraftingRecipeDisplay(shape.width(),shape.height(),shape.ingredients(),icon(result),shape.craftingStation());
    }
    public static boolean place(ServerPlayer p,ServerboundPlaceRecipePacket packet){
        int index=packet.recipe().index()-BASE;
        if(index<0||index>=PAGES.size())return false;
        if(!(p.containerMenu instanceof CraftingMenu menu)||packet.containerId()!=menu.containerId
            ||!menu.stillValid(p)||!allowed(p)||!menu.getCarried().isEmpty())return true;
        var page=PAGES.get(index);
        var before=snapshot(p,menu);
        var total=counts(p,menu);
        int max=page.name.equals("purify")?1:64;
        for(var e:page.costs.entrySet()){
            int have=total.getOrDefault(e.getKey(),0);
            if(have<e.getValue()){max=0;break;}
            max=Math.min(max,Math.min(64,have)/e.getValue());
        }
        for(var stack:page.layout)if(!stack.isEmpty())max=Math.min(max,stack.getMaxStackSize());
        int count=1;
        if(packet.useMaxItems())count=max;
        else if(menu.getResultSlot().hasItem()){
            var inGrid=new HashMap<Object,Integer>();
            for(int i=0;i<9;i++)add(inGrid,before.get(i));
            if((page.name.equals(Workshop.id(menu.getResultSlot().getItem()))||page.name.equals("load")||page.name.equals("purify"))
                &&page.ready(inGrid)&&inGrid.keySet().equals(page.costs.keySet())){
                int current=64;
                for(int i=0;i<9;i++)if(!before.get(i).isEmpty())
                    current=Math.min(current,before.get(i).getCount());
                if(current>=max)return true;
                count=current+1;
            }
        }
        var next=max==0?null:arrange(before,page,count);
        // Differently named or loaded items may not share a stack.
        while(next==null&&count>1)next=arrange(before,page,--count);
        boolean ghost=next==null;
        if(ghost){
            next=returnSpare(before,new ArrayList<>(Collections.nCopies(45,ItemStack.EMPTY)));
            if(next==null){
                p.sendOverlayMessage(Component.literal("Make room in your inventory first."));
                return true;
            }
        }
        menu.beginPlacingRecipe();
        try{
            for(int i=0;i<36;i++)p.getInventory().setItem(i,next.get(i+9));
            for(int i=0;i<9;i++)menu.getSlot(i+1).set(next.get(i));
        }finally{menu.finishPlacingRecipe(p.level(),null);}
        p.getInventory().setChanged();
        menu.broadcastChanges();
        if(ghost){
            var lines=missing(page,total);
            if(!lines.isEmpty())p.sendOverlayMessage(lines.getFirst());
            p.connection.send(new ClientboundPlaceGhostRecipePacket(menu.containerId,hint(page,lines)));
        }
        return true;
    }
}
