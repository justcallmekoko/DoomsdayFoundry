package ashfall;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import static ashfall.Ashfall.*;
import static ashfall.Workshop.*;

// All viewers share four real slots. The remaining cells are display-only.
public final class Centrifuge extends AbstractContainerMenu {
    static final int DURATION=1200;
    static final int INPUT=27,OUTPUT=35,PLAYER=36,TIMER=6,ARROW=33;
    private static final int STRIDE=2;
    private static final List<Object> keys=List.copyOf(recipes.get("crystal").keySet());
    private static int cost(int i){return recipes.get("crystal").get(keys.get(i));}

    static Machine machine(ServerLevel w,BlockPos pos){
        return state.centrifuges.computeIfAbsent(pos.asLong(),k->new Machine(w,pos));
    }
    static final class Machine extends SimpleContainer {
        final ServerLevel world;
        final BlockPos pos;
        final long key;
        // Keep exact stacks (including names and components) until the cycle finishes.
        final List<ItemStack> reserved=new ArrayList<>();
        Machine(ServerLevel w,BlockPos q){
            super(4);
            world=w;
            pos=q.immutable();
            key=q.asLong();
            String stored=state.centrifugeSlots.get(key);
            if(stored!=null)try{
                var ops=w.registryAccess().createSerializationContext(JsonOps.INSTANCE);
                var items=ItemStack.OPTIONAL_CODEC.listOf().parse(ops,JsonParser.parseString(stored)).getOrThrow();
                if(items.size()<4)throw new IllegalArgumentException("Missing slots");
                for(int i=0;i<4;i++)setItem(i,items.get(i));
                if(state.batches.containsKey(key))reserved.addAll(items.subList(4,items.size()));
            }catch(RuntimeException bad){
                state.unreadableSlots.put(key,stored);
                state.centrifugeSlots.remove(key);
                save();
                System.err.println("Centrifuge at "+pos+" could not restore slots. Saved in unreadableSlots. "+bad);
            }
        }
        void persist(){
            if(isEmpty()&&reserved.isEmpty())state.centrifugeSlots.remove(key);
            else{
                var ops=world.registryAccess().createSerializationContext(JsonOps.INSTANCE);
                var items=new ArrayList<>(List.of(getItem(0),getItem(1),getItem(2),getItem(3)));
                items.addAll(reserved);
                state.centrifugeSlots.put(key,ItemStack.OPTIONAL_CODEC.listOf().encodeStart(ops,items).getOrThrow().toString());
            }
            save();
        }
        void advance(){
            Long end=state.batches.get(key);
            if(end!=null&&end<=world.getGameTime()&&getItem(3).isEmpty()){
                state.batches.remove(key);
                reserved.clear();
                setItem(3,make("crystal"));
                persist();
            }
        }
        // Only start after a click has finished moving every stack.
        void commit(){
            if(!state.batches.containsKey(key)&&getItem(3).isEmpty()&&loaded()){
                for(int i=0;i<3;i++)reserved.add(removeItem(i,cost(i)));
                state.batches.put(key,world.getGameTime()+DURATION);
            }
            persist();
        }
        boolean loaded(){
            for(int i=0;i<3;i++)if(getItem(i).getCount()<cost(i)||!keys.get(i).equals(Table.key(getItem(i))))return false;
            return true;
        }
    }
    public static void broken(ServerLevel w,BlockPos pos){
        if(state==null||w.dimension()!=Level.OVERWORLD||!state.machines.remove(pos.asLong()))return;
        var m=machine(w,pos);
        m.advance();
        state.centrifuges.remove(m.key);
        state.centrifugeSlots.remove(m.key);
        state.batches.remove(m.key);
        for(int i=0;i<4;i++)m.reserved.add(m.removeItemNoUpdate(i));
        for(var stack:m.reserved)if(!stack.isEmpty())
            net.minecraft.world.Containers.dropItemStack(w,pos.getX(),pos.getY(),pos.getZ(),stack);
        m.reserved.clear();
        save();
    }
    static void open(ServerPlayer p,BlockPos q){
        var m=machine(p.level(),q);
        // Only the pack supplies this translation. Without it the client ignores the
        // bitmap argument and uses a plain title, including on older pack versions.
        var font=new net.minecraft.network.chat.FontDescription.Resource(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("ashfall","centrifuge"));
        var face=Component.literal("\ue000\ue001").withStyle(style->style.withFont(font).withColor(0xffffff).withoutShadow());
        var title=Component.translatableWithFallback("ashfall.menu.centrifuge","Centrifuge    Load ↓    Take ↓",face);
        p.openMenu(new SimpleMenuProvider((id,inv,player)->new Centrifuge(id,inv,m),title));
    }
    final Machine m;
    private final SimpleContainer display=new SimpleContainer(PLAYER);
    private long last=Long.MIN_VALUE;

    Centrifuge(int id,Inventory inventory,Machine machine){
        super(MenuType.GENERIC_9x4,id);
        m=machine;
        for(int i=0;i<PLAYER;i++){
            int x=8+i%9*18,y=18+i/9*18;
            int slot=i==OUTPUT?3:i>=INPUT&&(i-INPUT)%STRIDE==0?(i-INPUT)/STRIDE:-1;
            if(i==OUTPUT||slot>=0&&slot<3){
                addSlot(new Slot(m,slot,x,y,Slot.Section.CONTAINER){
                    public boolean mayPlace(ItemStack stack){return slot<3&&keys.get(slot).equals(Table.key(stack));}
                });
            }else{
                display.setItem(i,decoration(Items.STAINED_GLASS_PANE.gray()," ","panel"));
                addSlot(new Slot(display,i,x,y,Slot.Section.CONTAINER){
                    public boolean mayPickup(Player p){return false;}
                    public boolean mayPlace(ItemStack stack){return false;}
                    public ItemStack safeClone(Player p){return ItemStack.EMPTY;}
                });
            }
        }
        for(int i=0;i<3;i++){
            Object k=keys.get(i);
            var sample=k instanceof Item item?new ItemStack(item):make((String)k);
            sample.setCount(cost(i));
            display.setItem(STRIDE*i,named(sample,"Load "+cost(i)+" × "+sample.getHoverName().getString()+" below"));
        }
        addStandardInventorySlots(inventory,8,103);
        update();
    }
    private static ItemStack named(ItemStack item,String name){
        item.set(DataComponents.CUSTOM_NAME,Component.literal(name));
        return item;
    }
    private static ItemStack icon(Item item,String name){return named(new ItemStack(item),name);}
    private static ItemStack decoration(Item item,String name,String image){
        var stack=icon(item,name);
        if(image.equals("panel"))stack.set(DataComponents.TOOLTIP_DISPLAY,
            new net.minecraft.world.item.component.TooltipDisplay(false,true,new LinkedHashSet<>()));
        net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,stack,
            tag->tag.putString("foundry_ui",image));
        return stack;
    }
    private void update(){
        if(state==null||state.centrifuges.get(m.key)!=m)return;
        m.advance();
        Long end=state.batches.get(m.key);
        long left=end==null?(m.getItem(3).isEmpty()?-1:0):end-m.world.getGameTime();
        long step=left<=0?left:1+(left-1)/4;
        if(step==last)return;
        last=step;
        int percent=left<0?0:(int)((DURATION-left)*100/DURATION);
        String status=left<0?"Load the three slots under the samples":left==0?"Ready • Collect on the right":
            "Spinning • "+percent+"% • "+((left+19)/20)+"s left";
        var timer=icon(left<0?Items.HOPPER:left==0?Items.DYE.lime():Items.CLOCK,status);
        if(left>0)timer.setCount((int)((left+19)/20));
        display.setItem(TIMER,timer);
        int fill=left==0?16:percent*16/100;
        display.setItem(ARROW,decoration(left==0?Items.STAINED_GLASS_PANE.lime():
            left<0?Items.STAINED_GLASS_PANE.black():Items.STAINED_GLASS_PANE.yellow(),status,"flow"+fill));
    }
    public boolean stillValid(Player p){
        return state!=null&&state.centrifuges.get(m.key)==m&&p.level()==m.world&&p.mayBuild()&&!p.isSpectator()&&p.isAlive()
            &&m.world.isLoaded(m.pos)&&m.world.mayInteract(p,m.pos)&&state.machines.contains(m.key)
            &&m.world.getBlockState(m.pos).is(Blocks.BLAST_FURNACE)&&p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(m.pos))<=64;
    }
    public void broadcastChanges(){update();super.broadcastChanges();}
    public boolean canDragTo(Slot slot){return slot.container!=display&&slot.index!=OUTPUT;}
    public boolean canTakeItemForPickAll(ItemStack stack,Slot slot){return slot.container!=display;}
    public void clicked(int index,int button,ContainerInput type,Player p){
        if(!stillValid(p))return;
        super.clicked(index,button,type,p);
        m.commit();
        update();
    }
    public ItemStack quickMoveStack(Player p,int index){
        if(!stillValid(p)||index<0||index>=slots.size())return ItemStack.EMPTY;
        Slot from=slots.get(index);
        if(!from.mayPickup(p)||!from.hasItem())return ItemStack.EMPTY;
        ItemStack stack=from.getItem(),before=stack.copy();
        if(index<PLAYER){
            if(!moveItemStackTo(stack,PLAYER,slots.size(),true))return ItemStack.EMPTY;
        }else{
            int i=keys.indexOf(Table.key(stack));
            if(i<0||!moveItemStackTo(stack,INPUT+i*STRIDE,INPUT+i*STRIDE+1,false))return ItemStack.EMPTY;
        }
        if(stack.isEmpty())from.setByPlayer(ItemStack.EMPTY);
        else from.setChanged();
        from.onTake(p,stack);
        return before;
    }
}
