package ashfall;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import static ashfall.Workshop.*;

// One unit per occupied cell. Only the output slot of a real table can commit it.
public final class Table {
    private Table(){}
    public static boolean changedBatch(ItemStack moved,ItemStack next){
        return !next.isEmpty()&&!id(moved).isEmpty()&&!ItemStack.isSameItemSameComponents(moved,next);
    }
    public interface Output {
        void foundryPlan(Plan next);
    }
    public record Plan(ItemStack result,int[] take) {
        public void consume(CraftingMenu menu,CraftingContainer grid){
            // Commit the entire grid before announcing another result. Intermediate
            // states could themselves match recipes during a shift-click.
            for(int i=0;i<take.length;i++){
                if(take[i]==0)continue;
                var stack=grid.getItem(i);
                if(stack.getCount()==take[i])grid.removeItemNoUpdate(i);
                else stack.shrink(take[i]);
            }
            menu.slotsChanged(grid);
        }
    }
    // Armor follows the equipment silhouettes. Other recipes are shapeless.
    static final Map<String,String> armor=Map.of(
        "hood", "LHLG G   ",
        "coat", "L LLHLIII",
        "pants","IIIL LH H",
        "boots","   I IL H");
    static List<ItemStack> pattern(String name){
        String shape=armor.get(name);
        var slots=new ArrayList<ItemStack>();
        for(int i=0;i<9;i++){
            char c=shape.charAt(i);
            if(c==' '){slots.add(ItemStack.EMPTY);continue;}
            Item item=switch(c){
                case 'L'->Items.LEATHER;
                case 'H'->Items.HONEYCOMB;
                case 'G'->Items.GLASS;
                default->Items.IRON_INGOT;
            };
            slots.add(new ItemStack(item));
        }
        return slots;
    }
    private static Plan suit(String name,CraftingContainer grid){
        var expected=pattern(name);
        int[] take=new int[9];
        for(int i=0;i<9;i++){
            var slot=grid.getItem(i);
            var want=expected.get(i);
            if(want.isEmpty()){if(!slot.isEmpty())return null;continue;}
            if(!slot.is(want.getItem())||slot.getCount()<want.getCount())return null;
            take[i]=want.getCount();
        }
        return new Plan(make(name),take);
    }
    static Object key(ItemStack stack){
        if(Water.untreated(stack))return "untreated";
        String tag=id(stack);
        return tag.isEmpty()?stack.getItem():tag;
    }
    public static Plan match(ServerPlayer p,CraftingContainer grid){
        if(p.level().dimension()!=Level.OVERWORLD||!p.mayBuild()||!p.isAlive()||p.isSpectator()
            ||grid.getWidth()!=3||grid.getHeight()!=3)return null;
        var totals=new HashMap<Object,Integer>();
        Object[] keys=new Object[9];
        for(int i=0;i<9;i++){
            var stack=grid.getItem(i);
            if(stack.isEmpty())continue;
            Object key=key(stack);
            keys[i]=key;
            totals.merge(key,1,Integer::sum);
        }
        if(totals.size()<2)return null;
        String name=null;
        var cost=new HashMap<Object,Integer>();
        if(totals.keySet().equals(Set.of("warhead","crystal"))){
            name="load";
            cost.put("warhead",1);
        }else if(totals.keySet().equals(Set.of("purifier","untreated",Items.CHARCOAL))){
            name="purify";
            cost.put("purifier",1);
            cost.put("untreated",1);
            cost.put(Items.CHARCOAL,1);
        }else{
            for(var recipe:recipes.entrySet()){
                if(recipe.getKey().equals("crystal")||!recipe.getValue().keySet().equals(totals.keySet()))continue;
                if(armor.containsKey(recipe.getKey())){
                    var plan=suit(recipe.getKey(),grid);
                    if(plan!=null)return plan;
                    continue;
                }
                name=recipe.getKey();
                cost.putAll(recipe.getValue());
                break;
            }
            if(name==null)return null;
        }
        int mass=totals.getOrDefault("crystal",0);
        if(mass>0)cost.put("crystal",mass);
        if(!totals.equals(cost))return null;
        var loads=new ArrayList<Long>();
        int[] take=new int[9];
        for(int i=0;i<9;i++){
            var key=keys[i];
            if(key==null)continue;
            var stack=grid.getItem(i);
            if(name.equals("purify")&&key.equals("purifier"))continue;
            take[i]=1;
            if(key.equals("warhead"))loads.add(amount(stack,0));
            if(key.equals("missile")||key.equals("icbm"))loads.addFirst(amount(stack,0));
        }
        if(name.equals("purify"))return new Plan(new ItemStack(Items.WATER_BUCKET),take);
        if(name.equals("load")){
            long current=loads.getFirst();
            if(current>Long.MAX_VALUE-mass)return null;
            loads.set(0,current+mass);
            name="warhead";
        }else if(name.equals("warhead"))loads.add((long)mass);
        var result=make(name);
        if(!loads.isEmpty())stamp(result,loads);
        return new Plan(result,take);
    }
}
