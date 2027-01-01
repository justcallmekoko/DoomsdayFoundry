package ashfall;

import java.util.*;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import static ashfall.Ashfall.*;

final class Launcher extends SimpleContainer {
    final ServerLevel w;
    final BlockPos pos;
    final long key;
    Model model;
    long revision;
    static Launcher at(ServerLevel w,BlockPos q){
        return state.mounts.computeIfAbsent(q.asLong(),k->new Launcher(w,q));
    }
    Launcher(ServerLevel w,BlockPos q){
        super(1);
        this.w=w;
        pos=q.immutable();
        key=q.asLong();
        var json=state.mounted.get(key);
        if(json!=null)try{
            var stack=ItemStack.CODEC.parse(w.registryAccess().createSerializationContext(JsonOps.INSTANCE),
                JsonParser.parseString(json)).getOrThrow();
            if(!accepts(stack)||stack.getCount()!=1)throw new IllegalArgumentException("Invalid pad load");
            setItem(0,stack);
        }catch(RuntimeException bad){
            state.unreadableSlots.put(key,json);
            state.mounted.remove(key);
            save();
            System.err.println("Could not restore launcher at "+pos+" • "+bad);
        }
    }
    static boolean accepts(ItemStack item){return Set.of("missile","icbm","mirv").contains(Workshop.id(item));}
    boolean clear(){
        for(int i=1;i<=4;i++)if(!w.getBlockState(pos.above(i)).isAir())return false;
        return true;
    }
    void commit(){
        revision++;
        if(isEmpty()){
            state.mounted.remove(key);
            if(model!=null){model.viewers.forEach(model::remove);model=null;}
        }else state.mounted.put(key,ItemStack.CODEC.encodeStart(w.registryAccess().createSerializationContext(JsonOps.INSTANCE),getItem(0)).getOrThrow().toString());
        save();
    }
    ItemStack take(){
        var stack=removeItemNoUpdate(0);
        commit();
        return stack;
    }
    static void render(ServerLevel w){
        for(long key:List.copyOf(state.mounted.keySet())){
            var pos=BlockPos.of(key);
            var m=state.mounts.get(key);
            if(!w.isLoaded(pos)||w.players().stream().noneMatch(p->pos.closerToCenterThan(p.position(),240))){
                if(m!=null&&m.model!=null){m.model.viewers.forEach(m.model::remove);m.model=null;}
                continue;
            }
            m=at(w,pos);
            if(m.isEmpty())continue;
            if(m.model==null)m.model=new Model(w);
            m.model.show(w,Vec3.atCenterOf(pos).add(0,3.4,0),new Vec3(0,1,0),true);
        }
    }
    static void open(ServerPlayer p,BlockPos q){
        var w=p.level();
        if(!Sites.pad(w,q)){reply(p,LaunchPanel.BUILD,false);return;}
        if(Sites.loaded(w,q)){reply(p,"Stored missile. Connect a computer or use /df salvage.",false);return;}
        var mount=at(w,q);
        if(mount.isEmpty()&&!mount.clear()){reply(p,"Clear four blocks above the controller.",false);return;}
        var font=new FontDescription.Resource(net.minecraft.resources.Identifier.fromNamespaceAndPath("ashfall","loader"));
        var art=Component.literal("\ue000\ue001").withStyle(s->s.withFont(font).withColor(0xffffff).withoutShadow());
        var title=Component.translatableWithFallback("ashfall.menu.loader","Pad   •   Missile in center",art);
        p.openMenu(new SimpleMenuProvider((id,inv,user)->new Menu(id,inv,mount),title));
    }
    static final class Menu extends AbstractContainerMenu {
        final Launcher mount;
        static final int CENTER=13;
        Menu(int id,Inventory inv,Launcher m){
            super(MenuType.GENERIC_9x3,id);
            mount=m;
            var art=new SimpleContainer(27);
            for(int i=0;i<27;i++){
                int x=8+18*(i%9),y=18+18*(i/9);
                if(i==CENTER)addSlot(new Slot(m,0,x,y,Slot.Section.CONTAINER){
                    public int getMaxStackSize(){return 1;}
                    public boolean mayPlace(ItemStack s){return accepts(s)&&m.clear();}
                });
                else{
                    art.setItem(i,Centrifuge.decoration(Items.STAINED_GLASS_PANE.gray()," ","panel"));
                    addSlot(new Slot(art,i,x,y,Slot.Section.CONTAINER){
                        public boolean mayPickup(Player p){return false;}
                        public boolean mayPlace(ItemStack s){return false;}
                        public ItemStack safeClone(Player p){return ItemStack.EMPTY;}
                    });
                }
            }
            addStandardInventorySlots(inv,8,85);
        }
        public boolean stillValid(Player p){
            return state!=null&&state.mounts.get(mount.key)==mount&&p.level()==mount.w&&p.isAlive()&&p.mayBuild()
                &&!p.isSpectator()&&mount.pos.closerToCenterThan(p.position(),6)&&mount.w.mayInteract(p,mount.pos)
                &&Sites.pad(mount.w,mount.pos)&&!Sites.loaded(mount.w,mount.pos);
        }
        public boolean canDragTo(Slot slot){return slot.index>=27;}
        public boolean canTakeItemForPickAll(ItemStack item,Slot slot){return slot.index>=27||slot.index==CENTER;}
        public void clicked(int i,int b,ContainerInput type,Player p){
            if(!stillValid(p))return;
            var before=mount.getItem(0).copy();
            super.clicked(i,b,type,p);
            if(!ItemStack.matches(before,mount.getItem(0)))mount.commit();
        }
        public ItemStack quickMoveStack(Player p,int i){
            if(!stillValid(p)||i<0||i>=slots.size())return ItemStack.EMPTY;
            var from=getSlot(i);
            if(!from.hasItem()||!from.mayPickup(p))return ItemStack.EMPTY;
            var s=from.getItem();
            var copy=s.copy();
            if(i==CENTER){
                if(!moveItemStackTo(s,27,slots.size(),true))return ItemStack.EMPTY;
            }else{
                var slot=getSlot(CENTER);
                if(slot.hasItem()||!slot.mayPlace(s))return ItemStack.EMPTY;
                slot.setByPlayer(s.split(1));
            }
            if(s.isEmpty())from.setByPlayer(ItemStack.EMPTY);
            else from.setChanged();
            from.onTake(p,s);
            return copy;
        }
    }
}
