package ashfall;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.equipment.*;
import net.minecraft.resources.*;

import net.minecraft.world.item.component.CustomData;
import static net.minecraft.world.item.Items.*;

final class Workshop {
    static final Map<String,Map<Object,Integer>> recipes=new LinkedHashMap<>();
    static final Map<String,Item> models=new HashMap<>();
    static void recipe(String name,Item model,Object... pairs){
        Map<Object,Integer> costs=new LinkedHashMap<>();
        for(int i=0;i<pairs.length;i+=2)costs.put(pairs[i],(Integer)pairs[i+1]);
        recipes.put(name,costs);
        models.put(name,model);
    }
    static {
        models.put("uranium",DEEPSLATE_EMERALD_ORE);
        models.put("tainted",ROTTEN_FLESH);
        recipe("purifier",HEAVY_CORE,IRON_INGOT,4,COPPER_INGOT,3,GLASS,2,CHARCOAL,2);
        recipe("antirad",HONEY_BOTTLE,GLASS_BOTTLE,1,NETHER_WART,2,GOLDEN_CARROT,1,GLOWSTONE_DUST,2);
        recipe("counter",CLOCK,IRON_INGOT,4,REDSTONE,4,QUARTZ,2);
        recipe("receiver",COMPASS,COMPASS,1,ENDER_EYE,2,REDSTONE_BLOCK,2);
        recipe("hood",LEATHER_HELMET,LEATHER,5,HONEYCOMB,4,GLASS,2);
        recipe("coat",LEATHER_CHESTPLATE,LEATHER,8,HONEYCOMB,6,IRON_INGOT,4);
        recipe("pants",LEATHER_LEGGINGS,LEATHER,7,HONEYCOMB,5,IRON_INGOT,3);
        recipe("boots",LEATHER_BOOTS,LEATHER,4,HONEYCOMB,3,IRON_INGOT,2);
        recipe("centrifuge",BLAST_FURNACE,IRON_BLOCK,8,PISTON,4,DIAMOND,4,REDSTONE_BLOCK,4);
        recipe("crystal",EMERALD,"uranium",4,AMETHYST_SHARD,8,BLAZE_POWDER,4);
        recipe("warhead",NETHER_STAR,"crystal",3,NETHER_STAR,1,OBSIDIAN,16);
        recipe("engine",FIRE_CHARGE,BLAZE_ROD,12,IRON_BLOCK,4,ENDER_PEARL,8);
        recipe("frame",IRON_BARS,IRON_BLOCK,8,GOLD_INGOT,8,OBSIDIAN,8);
        recipe("guidance",ENDER_EYE,ENDER_EYE,4,DIAMOND,4,REDSTONE_BLOCK,4);
        recipe("rocket",FIREWORK_ROCKET,"frame",1,"engine",1,"guidance",1);
        recipe("missile",FIREWORK_ROCKET,"rocket",1,"warhead",1);
        recipe("icbm",END_ROD,"missile",1,"engine",2,NETHERITE_INGOT,1);
        recipe("mirv",TRIDENT,"icbm",1,"warhead",2,"guidance",2,NETHERITE_INGOT,1);
        recipe("computer",REDSTONE_BLOCK,REDSTONE_BLOCK,1,COMPARATOR,2,GLASS,4,IRON_BLOCK,4);
        recipe("pad",LODESTONE,LODESTONE,1,"guidance",1,IRON_BLOCK,8);
    }
    static String label(String id){
        return switch(id){
            case "purifier"->"Water purifier";
            case "uranium"->"Raw uranium";
            case "antirad"->"Anti-radiation medicine";
            case "counter"->"Geiger counter + dosimeter";
            case "receiver"->"Early warning receiver";
            case "crystal"->"Uranium-235 • 1 kg";
            case "computer"->"Launch computer";
            case "pad"->"Launch pad controller";
            case "hood","coat","pants","boots"->"Hazmat "+id;
            case "tainted"->"Irradiated meat • unsafe";
            case "icbm","mirv"->id.toUpperCase(Locale.ROOT);
            default->Character.toUpperCase(id.charAt(0))+id.substring(1);
        };
    }
    static ItemStack make(String id){
        Item model=models.get(id);
        boolean armor=model==LEATHER_HELMET||model==LEATHER_CHESTPLATE||model==LEATHER_LEGGINGS||model==LEATHER_BOOTS;
        // No vanilla crafting recipes take poisonous potatoes. Only medicine has a use action.
        ItemStack s=new ItemStack(armor?model:POISONOUS_POTATO);
        s.remove(DataComponents.FOOD);
        if(id.equals("antirad")){
            s.set(DataComponents.MAX_STACK_SIZE,16);
            s.set(DataComponents.USE_REMAINDER,new ItemStack(HONEY_BOTTLE).get(DataComponents.USE_REMAINDER));
            s.set(DataComponents.CONSUMABLE,net.minecraft.world.item.component.Consumables.DEFAULT_DRINK);
            s.set(DataComponents.USE_COOLDOWN,new net.minecraft.world.item.component.UseCooldown(5,
                Optional.of(Identifier.fromNamespaceAndPath("ashfall","antirad"))));
        }else s.remove(DataComponents.CONSUMABLE);
        s.set(DataComponents.ITEM_MODEL,new ItemStack(model).get(DataComponents.ITEM_MODEL));
        s.set(DataComponents.CUSTOM_NAME,Component.literal("§bDoomsdayFoundry §7/ §f"+label(id)));
        CustomData.update(DataComponents.CUSTOM_DATA,s,t->t.putString("ashfall",id));
        return s;
    }
    static ItemStack panel(String part,Item item){
        var stack=new ItemStack(item);
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.putString("ashfall",part));
        return stack;
    }
    static final ResourceKey<EquipmentAsset> SUIT=ResourceKey.create(EquipmentAssets.ROOT_ID,Identifier.fromNamespaceAndPath("ashfall","hazmat"));
    public static void appearance(ItemStack stack,boolean pack){
        var gear=stack.get(DataComponents.EQUIPPABLE);
        if(gear!=null&&Set.of("hood","coat","pants","boots").contains(id(stack))){
            var asset=Optional.of(pack?SUIT:EquipmentAssets.LEATHER);
            if(!gear.assetId().equals(asset))stack.set(DataComponents.EQUIPPABLE,new Equippable(
                gear.slot(),gear.equipSound(),asset,gear.cameraOverlay(),gear.allowedEntities(),gear.dispensable(),
                gear.swappable(),gear.damageOnHurt(),gear.equipOnInteract(),gear.canBeSheared(),gear.shearingSound()));
        }
    }
    static void update(ServerPlayer p,boolean pack){
        var inv=p.getInventory();
        for(int i=0;i<inv.getContainerSize();i++){
            var stack=inv.getItem(i);
            if(stack.isEmpty()||!stack.has(DataComponents.CUSTOM_DATA))continue;
            String key=id(stack);
            if(key.isEmpty())continue;
            appearance(stack,pack);
            var name=stack.get(DataComponents.CUSTOM_NAME);
            if(name==null)continue;
            String old=name.getString();
            if(!old.startsWith("§bDoomsdayFoundry "))continue;
            if(key.equals("counter")&&old.endsWith("Geiger counter"))
                stack.set(DataComponents.CUSTOM_NAME,make(key).get(DataComponents.CUSTOM_NAME));
            if(key.equals("crystal")&&old.endsWith("Refined uranium crystal"))
                stack.set(DataComponents.CUSTOM_NAME,make(key).get(DataComponents.CUSTOM_NAME));
            if(old.endsWith(" crystals")&&Set.of("warhead","missile","icbm","mirv").contains(key)){
                List<Long> masses=new ArrayList<>();
                for(int j=0;j<(key.equals("mirv")?3:1);j++)masses.add(amount(stack,j));
                stamp(stack,masses);
            }
        }
    }
    static String id(ItemStack s){
        var data=s.get(DataComponents.CUSTOM_DATA);
        return data==null?"":data.copyTag().getStringOr("ashfall","");
    }
    static boolean has(ServerPlayer p,String id){
        return p.getInventory().contains(s->id(s).equals(id));
    }
    static boolean pay(ServerPlayer p,Map<Object,Integer> costs){
        return spend(p,costs,null);
    }
    static boolean spend(ServerPlayer p,Map<Object,Integer> costs,List<Long> loads){
        return spend(p,costs,loads,null);
    }
    static boolean spend(ServerPlayer p,Map<Object,Integer> costs,List<Long> loads,List<ItemStack> reserved){
        var remaining=new LinkedHashMap<>(costs);
        Map<Integer,Integer> take=new HashMap<>();
        var inv=p.getInventory();
        for(int k=-1;k<inv.getContainerSize();k++){
            int i=k<0?inv.getSelectedSlot():k;
            if(k>=0&&i==inv.getSelectedSlot())continue;
            var s=inv.getItem(i);
            if(s.isEmpty())continue;
            String tag=id(s);
            Object key=tag.isEmpty()?s.getItem():tag;
            int want=remaining.getOrDefault(key,0);
            if(want==0)continue;
            take.put(i,Math.min(want,s.getCount()));
            if(loads!=null){
                if(tag.equals("warhead"))for(int j=0;j<take.get(i);j++)loads.add(amount(s,0));
                if(tag.equals("missile")||tag.equals("icbm"))loads.addFirst(amount(s,0));
            }
            if(want<=s.getCount())remaining.remove(key);
            else remaining.put(key,want-s.getCount());
        }
        if(!remaining.isEmpty())return false;
        take.forEach((slot,count)->{
            var spent=inv.removeItem(slot,count);
            if(reserved!=null)reserved.add(spent);
        });
        return true;
    }
    static long payload(String kind,ItemStack item,int index){
        return kind.equals("site")?3:amount(item,index);
    }
    static long amount(ItemStack item,int i){
        var data=item.get(DataComponents.CUSTOM_DATA);
        long n=data==null?3:data.copyTag().getLongOr("charge"+i,3L);
        return n>0?n:3;
    }
    static ItemStack selected(ServerPlayer p,String kind){
        if(id(p.getMainHandItem()).equals(kind))return p.getMainHandItem();
        var inv=p.getInventory();
        for(int i=0;i<inv.getContainerSize();i++)if(id(inv.getItem(i)).equals(kind))return inv.getItem(i);
        return ItemStack.EMPTY;
    }
    // Keep legacy item tags, saved fields and command aliases readable.
    static String commandId(String key){return key.equals("crystal")?"u235":key;}
    static String mass(List<Long> loads){
        return String.join(" / ",loads.stream().map(v->v+" kg").toList())+" U-235";
    }
    static void stamp(ItemStack s,List<Long> loads){
        CustomData.update(DataComponents.CUSTOM_DATA,s,t->{
            for(int i=0;i<loads.size();i++)t.putLong("charge"+i,loads.get(i));
        });
        s.set(DataComponents.CUSTOM_NAME,Component.literal("§bDoomsdayFoundry §7/ §f"+label(id(s))+" §6"+mass(loads)));
    }
    static int count(ServerPlayer p,String value){
        if(value.equals("all")){
            int n=0;
            var inv=p.getInventory();
            for(int i=0;i<inv.getContainerSize();i++)if(id(inv.getItem(i)).equals("crystal"))n+=inv.getItem(i).getCount();
            return n;
        }
        try{return Integer.parseInt(value);}catch(NumberFormatException ex){return 0;}
    }
    static String describe(String name){
        var parts=new StringJoiner(", ");
        recipes.get(name).forEach((k,n)->parts.add(k.equals("crystal")?n+" kg U-235":n+" × "+(k instanceof Item i?new ItemStack(i).getHoverName().getString():label((String)k))));
        return label(name)+" ← "+parts;
    }
    static void give(ServerPlayer p,String name){
        give(p,make(name));
    }
    static void give(ServerPlayer p,ItemStack s){
        if(!p.getInventory().add(s))p.drop(s,false,null);
    }
}
