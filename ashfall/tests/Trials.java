package ashfall;

import carpet.*;
import carpet.patches.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static ashfall.Ashfall.*;
import static ashfall.Workshop.*;

public class Trials implements ModInitializer,CarpetExtension {
    int tick;
    boolean ended,restart;
    ServerLevel w;
    ServerPlayer p,untreated;
    static final BlockPos home=new BlockPos(0,230,0);
    static final Point impact=new Point(32,230,0);
    static final UUID pilot=UUID.fromString("403ed827-d929-4767-8955-542e33936987");
    public void onInitialize(){CarpetServer.manageExtension(this);}
    static void check(boolean ok,String name){
        if(!ok)throw new AssertionError(name);
        System.out.println("ASH PASS "+name);
    }
    void move(BlockPos q){
        p.teleportTo(w,q.getX()+.5,q.getY(),q.getZ()+.5,Set.of(),0,0,true);
    }
    void block(BlockPos q,net.minecraft.world.level.block.Block b){w.setBlockAndUpdate(q,b.defaultBlockState());}
    static int columnIndex(BlockPos q){
        return ((q.getZ()&15)<<4)|(q.getX()&15);
    }
    static final BlockPos ashBase=new BlockPos(-325,240,-311);
    void testDrift(){
        var original=state.zones;
        var c=net.minecraft.world.level.ChunkPos.containing(ashBase.east(128));
        var center=c.getBlockAt(8,240,8);
        w.getChunkAt(center);
        var zone=new Zone(new Point(center.west(120)),100,3);
        var storm=new AshDrift.Storm(zone,zone.charge());
        state.zones=new Fallout();
        state.zones.add(zone);
        var base=new ArrayList<BlockPos>();
        try{
            int inside=0,outside=0;
            for(int i=0;i<256;i++){
                var q=c.getBlockAt(i&15,240,i>>4);
                base.add(q);
                block(q,Blocks.STONE);
                if(storm.sample(q.getX(),q.getZ())!=0)inside++;
                if(storm.sample(q.getX()+2048,q.getZ())!=0)outside++;
            }
            check(inside>0&&inside<256&&outside==0,"weather shaped coverage beyond observer square");
            var natural=base.getFirst().above();
            block(natural,Blocks.SNOW);
            check(AshDrift.apply(w,c,storm.start()-1)==0,"no early ash");
            for(var q:base.subList(1,256))AshLayers.settle(w,q.getX(),q.getZ(),storm.start()+200,30);
            check(AshDrift.apply(w,c,storm.end()+1000)>0,"repair old square");
            check(!AshLayers.contains(w,natural)&&w.getBlockState(natural).is(Blocks.SNOW),"repair leaves ordinary snow");
            BlockPos cleared=null;
            for(var q:base.subList(1,256)){
                boolean expected=storm.sample(q.getX(),q.getZ())!=0;
                check(AshLayers.contains(w,q.above())==expected,"old deposits follow storm");
                if(expected)cleared=q.above();
            }
            block(cleared,Blocks.AIR);
            check(AshDrift.apply(w,c,storm.end()+2000)==0&&w.getBlockState(cleared).isAir(),"cleared ash stays cleared");
            for(var q:base)block(q.above(),Blocks.AIR);
            state.ashThrough.remove(c.pack());
            check(AshDrift.apply(w,c,storm.end()+2000)==inside,"delayed chunk catches up");
            for(var q:base){
                long sample=storm.sample(q.getX(),q.getZ());
                if(sample!=0)check(state.ashActivity.get(q.above().asLong())==sample,"catch-up keeps original ash age");
            }
        }finally{
            for(var q:base){block(q.above(),Blocks.AIR);block(q,Blocks.AIR);}
            state.ashThrough.remove(c.pack());
            state.zones=original;
        }
    }
    void testAsh(){
        testDrift();
        var base=ashBase;
        var pos=base.above();
        block(base,Blocks.STONE);
        var saved=state.zones;
        long now=w.getGameTime();
        var observer=new Point(pos).center();
        try{
            state.zones=new Fallout();
            state.zones.add(new Zone(new Point(pos.west(400)),now-500,3));
            int flakes=Effects.ashCount(observer,now);
            check(flakes>0&&Effects.field(observer,now)==0,"ash beyond the radiation field");
            check(AshLayers.exposure(w,observer,now,flakes)>0&&AshLayers.deposits(w,observer,now)==0,"air alone");
            block(pos.above(3),Blocks.GLASS);
            check(AshLayers.exposure(w,observer,now,flakes)==0,"roof excludes falling dust");
            block(pos.above(3),Blocks.AIR);
            check(AshLayers.settle(w,pos.getX(),pos.getZ(),now,flakes),"deposit active ash");
            state.zones.clear();
            double r=AshLayers.exposure(w,observer,now,0);
            check(r>Effects.TRACE&&AshLayers.exposure(w,observer,now+24000,0)==r/2
                &&AshLayers.exposure(w,observer,now+48000,0)==r/4,"settled ash independent half-life");
            check(AshLayers.deposits(w,observer.add(2,0,0),now)<r
                &&AshLayers.deposits(w,observer.add(4,0,0),now)==0,"local ash falloff");
            block(pos,Blocks.AIR);
            check(AshLayers.deposits(w,observer,now)==0&&!state.ashActivity.containsKey(pos.asLong()),"ash cleanup");
            block(pos,Blocks.SNOW);
            AshLayers.settle(w,pos.getX(),pos.getZ(),now,flakes);
            check(AshLayers.deposits(w,observer,now)==0,"ordinary snow stays harmless");
            block(pos,Blocks.AIR);
        }finally{state.zones=saved;}
        var layers=net.minecraft.world.level.block.SnowLayerBlock.LAYERS;
        check(AshLayers.settle(w,base.getX(),base.getZ())&&AshLayers.contains(w,pos),"first ash deposit");
        for(int i=0;i<16;i++)check(!AshLayers.settle(w,base.getX(),base.getZ())
            &&w.getBlockState(pos).getValue(layers)==1,"uniform ash "+i);
        var drift=Blocks.SNOW.defaultBlockState().setValue(layers,4);
        w.setBlock(pos,drift,2);
        block(base.west(),Blocks.STONE);
        w.setBlock(pos.west(),drift,2);
        AshLayers.mark(w,pos.above(),true);
        AshLayers.flatten(w,w.getChunkAt(pos));
        check(!AshLayers.contains(w,pos.above()),"stale drift marker pruned");
        check(w.getBlockState(pos).getValue(layers)==1&&w.getBlockState(pos.west()).getValue(layers)==4,
            "old ash flattened without changing natural snow");
        block(pos,Blocks.AIR);
        check(!AshLayers.contains(w,pos),"clearing ash removes marker");
        block(pos,Blocks.SNOW);
        check(!AshLayers.settle(w,base.getX(),base.getZ())&&!AshLayers.contains(w,pos),"ordinary snow left untouched");
        block(pos,Blocks.AIR);
        block(base.east(),Blocks.WATER);
        check(!AshLayers.settle(w,base.getX()+1,base.getZ()),"ash skips water");
        block(base.east(),Blocks.STONE);
        block(base.east().above(5),Blocks.STONE);
        check(AshLayers.settle(w,base.getX()+1,base.getZ())&&w.getBlockState(pos.east()).isAir()
            &&AshLayers.contains(w,base.east().above(6)),"roof shields ground");
        check(AshLayers.settle(w,base.getX(),base.getZ(),now,24),"ash ready to save");
        check(!AshLayers.settle(w,120000,90000)&&w.getChunkSource().getChunkNow(7500,5625)==null,"ash cannot load distant terrain");
    }
    void bookClick(net.minecraft.world.inventory.CraftingMenu menu,String name,boolean max){
        int index=0;
        while(!Book.PAGES.get(index).name().equals(name))index++;
        p.connection.handlePlaceRecipe(new net.minecraft.network.protocol.game.ServerboundPlaceRecipePacket(
            menu.containerId,new net.minecraft.world.item.crafting.display.RecipeDisplayId(Book.BASE+index),max));
    }
    void testBook(net.minecraft.world.inventory.CraftingMenu menu){
        var inv=p.getInventory();
        var grid=menu.getInputGridSlots();
        var output=menu.getResultSlot();
        var pick=net.minecraft.world.inventory.ContainerInput.PICKUP;
        check(Book.PAGES.size()==21&&Book.PAGES.stream().noneMatch(x->x.name().equals("crystal")),"book has table recipes only");
        for(var page:Book.PAGES){
            inv.clearContent();
            for(var slot:grid)slot.set(ItemStack.EMPTY);
            int i=0;
            for(var stack:page.layout())if(!stack.isEmpty()){
                check(stack.getCount()==1,"one item per book slot "+page.name());
                var item=stack.copy();
                if(Water.untreated(item)||item.is(Items.WATER_BUCKET))
                    net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,item,t->t.putLong("df_water",1234L));
                inv.setItem(i++,item);
            }
            bookClick(menu,page.name(),false);
            String name=page.name();
            check(switch(name){
                case "load"->id(output.getItem()).equals("warhead")&&amount(output.getItem(),0)==4;
                case "purify"->output.getItem().is(Items.WATER_BUCKET)&&!Water.untreated(output.getItem());
                default->id(output.getItem()).equals(name);
            },"book click "+name);
            menu.clicked(0,0,pick,p);
            check(!menu.getCarried().isEmpty()&&grid.stream().filter(slot->slot.hasItem()).count()==(name.equals("purify")?1:0),
                "book pickup "+name);
            menu.setCarried(ItemStack.EMPTY);
        }
        inv.clearContent();
        var missile=make("missile");
        stamp(missile,List.of(64L));
        inv.setItem(0,missile);inv.setItem(1,make("engine").copyWithCount(3));
        inv.setItem(2,new ItemStack(Items.NETHER_BRICK));
        var upgrade=Book.PAGES.stream().filter(page->page.name().equals("icbm")).findFirst().orElseThrow();
        var missing=Book.missing(upgrade,Book.counts(p,menu));
        check(missing.size()==1&&missing.getFirst().getString().contains("Netherite Ingot"),"ICBM missing ingot hint");
        bookClick(menu,"icbm",false);
        check(!output.hasItem()&&inv.getItem(2).is(Items.NETHER_BRICK)&&inv.getItem(1).getCount()==3,"reject brick without spending");
        inv.setItem(3,new ItemStack(Items.NETHERITE_INGOT));
        bookClick(menu,"icbm",false);
        check(id(output.getItem()).equals("icbm")&&amount(output.getItem(),0)==64,"ICBM with loaded missile");
        menu.clicked(0,0,pick,p);
        check(id(menu.getCarried()).equals("icbm")&&inv.getItem(1).getCount()==1&&inv.getItem(2).is(Items.NETHER_BRICK)
            &&inv.getItem(3).isEmpty(),"ICBM upgrade consumes two engines and one ingot");
        menu.setCarried(ItemStack.EMPTY);
        inv.clearContent();
        inv.setItem(0,new ItemStack(Items.DIRT,12));
        grid.getFirst().set(new ItemStack(Items.DIRT,3));
        bookClick(menu,"counter",false);
        check(!output.hasItem()&&inv.getItem(0).getCount()==15&&!grid.getFirst().hasItem(),"ghost returns grid items");
        for(int i=0;i<36;i++)inv.setItem(i,new ItemStack(Items.STONE,64));
        grid.getFirst().set(new ItemStack(Items.DIAMOND,7));
        bookClick(menu,"counter",false);
        check(grid.getFirst().getItem().getCount()==7&&inv.getItem(35).getCount()==64,"no loss with full inventory");
        grid.getFirst().set(ItemStack.EMPTY);
        inv.clearContent();
        inv.setItem(0,new ItemStack(Items.IRON_INGOT,24));
        inv.setItem(1,new ItemStack(Items.QUARTZ,10));
        inv.setItem(2,new ItemStack(Items.REDSTONE,20));
        bookClick(menu,"counter",false);
        bookClick(menu,"counter",false);
        check(grid.get(0).getItem().getCount()==2&&inv.getItem(0).getCount()==16,"repeat click adds one batch");
        bookClick(menu,"counter",true);
        menu.clicked(0,0,net.minecraft.world.inventory.ContainerInput.QUICK_MOVE,p);
        check(selected(p,"counter").getCount()==5&&inv.getItem(0).getCount()==4,"book max click conserves stock");
        inv.clearContent();
        for(int i=0;i<2;i++){
            var bucket=new ItemStack(Items.WATER_BUCKET);
            long code=123+i;
            net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,bucket,t->t.putLong("df_water",code));
            inv.setItem(i,bucket);
        }
        inv.setItem(2,make("purifier").copyWithCount(2));
        inv.setItem(3,new ItemStack(Items.CHARCOAL,2));
        bookClick(menu,"purify",true);
        check(output.hasItem()&&inv.getItem(2).getCount()==1&&Water.untreated(inv.getItem(1)),"shift click one bucket");
        for(var slot:grid)slot.set(ItemStack.EMPTY);
        inv.clearContent();
        var a=make("warhead");
        var b=make("warhead");
        stamp(a,List.of(8L));stamp(b,List.of(11L));
        inv.setItem(0,a);inv.setItem(1,b);
        inv.setItem(2,make("icbm"));
        inv.setItem(3,make("guidance").copyWithCount(2));
        inv.setItem(4,new ItemStack(Items.NETHERITE_INGOT));
        bookClick(menu,"mirv",false);
        check(id(output.getItem()).equals("mirv")&&amount(output.getItem(),1)==8&&amount(output.getItem(),2)==11,
            "distinct component loads preserved");
        for(var slot:grid)slot.set(ItemStack.EMPTY);
        inv.clearContent();
    }
    void testSeedTerrain(){
        var chunks=w.getChunkSource();
        var gen=chunks.getGenerator();
        var random=chunks.randomState();
        var source=new net.minecraft.world.level.biome.BiomeManager(
            gen.getBiomeSource().createUncachedResolver(random),
            net.minecraft.world.level.biome.BiomeManager.obfuscateSeed(w.getSeed()));
        var chart=new WorldChart(820000,-630000,192);
        var remote=new boolean[224*96];
        var pixels=new byte[remote.length];
        pixels[0]=52;
        for(int i=80;i<144;i++)remote[48*224+i]=true;
        var result=java.util.Base64.getDecoder().decode(SeedTerrain.render(w,chart,pixels,remote,()->true).join());
        check(result[0]==52,"surface leaves live map pixels untouched");
        for(int i=80;i<144;i++){
            int x=chart.x()+(i-112)*32,z=chart.z();
            var column=gen.getBaseColumn(x,z,w,random);
            int y=column.topBlockY();
            String key=source.getBiome(x,y,z).unwrapKey().orElseThrow().identifier().getPath();
            check(result[48*224+i]==SeedTerrain.shade(key,y-column.findTopSolidBlockY(),0)
                &&chunks.getChunkNow(x>>4,z>>4)==null,"seed column and biome without loading chunk "+i);
        }
    }
    void testTable(){
        testSeedTerrain();
        var inv=p.getInventory();
        inv.clearContent();
        var bench=home.west();
        p.openMenu(w.getBlockState(bench).getMenuProvider(w,bench));
        var menu=(net.minecraft.world.inventory.CraftingMenu)p.containerMenu;
        testBook(menu);
        var grid=menu.getInputGridSlots();
        var out=menu.getResultSlot();
        var pick=net.minecraft.world.inventory.ContainerInput.PICKUP;
        for(var recipe:recipes.entrySet()){
            int i=0;
            String key=recipe.getKey();
            if(Table.armor.containsKey(key)){
                var totals=new HashMap<Object,Integer>();
                for(var stack:Table.pattern(key)){
                    if(!stack.isEmpty())totals.merge(stack.getItem(),stack.getCount(),Integer::sum);
                    grid.get(i++).set(stack);
                }
                check(totals.equals(recipe.getValue()),"armor totals "+key);
            }else if(key.equals("crystal")){
                for(var entry:recipe.getValue().entrySet()){
                    var stack=entry.getKey() instanceof String tag?make(tag):new ItemStack((Item)entry.getKey());
                    grid.get(i++).set(stack.copyWithCount(entry.getValue()));
                }
            }else for(var entry:recipe.getValue().entrySet()){
                for(int n=0;n<entry.getValue();n++)
                    grid.get(i++).set(entry.getKey() instanceof String tag?make(tag):new ItemStack((Item)entry.getKey()));
            }
            if(key.equals("crystal")){
                check(!out.hasItem(),"no instant centrifuge bypass");
                for(var slot:grid)slot.set(ItemStack.EMPTY);
                continue;
            }
            check(id(out.getItem()).equals(key),"table preview "+key);
            menu.clicked(0,0,pick,p);
            check(id(menu.getCarried()).equals(key)&&grid.stream().noneMatch(slot->slot.hasItem())&&!out.hasItem(),"table take "+key);
            menu.setCarried(ItemStack.EMPTY);
        }
        grid.get(0).set(new ItemStack(Items.OAK_LOG));
        check(out.getItem().is(Items.OAK_PLANKS),"vanilla recipe preview");
        menu.clicked(0,0,pick,p);
        check(menu.getCarried().getCount()==4&&!grid.getFirst().hasItem(),"vanilla crafting intact");
        menu.setCarried(ItemStack.EMPTY);
        for(int i=0;i<3;i++)grid.get(i).set(new ItemStack(List.of(Items.ENDER_EYE,Items.DIAMOND,Items.REDSTONE_BLOCK).get(i),4));
        check(!out.hasItem(),"three big stacks cannot replace nine slots");
        for(int i=0;i<9;i++)grid.get(i).set(new ItemStack(List.of(Items.ENDER_EYE,Items.DIAMOND,Items.REDSTONE_BLOCK).get(i%3),i==8?2:3));
        check(id(out.getItem()).equals("guidance"),"nine guidance slots");
        menu.clicked(0,0,pick,p);
        check(id(menu.getCarried()).equals("guidance")&&grid.get(0).getItem().getCount()==2
            &&grid.get(8).getItem().getCount()==1,"one per occupied slot");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(0,0,net.minecraft.world.inventory.ContainerInput.QUICK_MOVE,p);
        check(selected(p,"guidance").getCount()==1&&grid.get(0).getItem().getCount()==1
            &&!grid.get(8).hasItem()&&!out.hasItem(),"shift click stops at shortest stack");
        grid.get(8).set(new ItemStack(Items.DIRT));
        check(!out.hasItem(),"extra ingredient invalidates preview");
        for(var slot:grid)slot.set(ItemStack.EMPTY);
        inv.clearContent();
        inv.setItem(0,new ItemStack(Items.BLAZE_ROD,64));
        inv.setItem(1,new ItemStack(Items.BLAZE_ROD,16));
        inv.setItem(2,new ItemStack(Items.IRON_BLOCK,60));
        for(int i=3;i<6;i++)inv.setItem(i,new ItemStack(Items.ENDER_PEARL,16));
        bookClick(menu,"engine",true);
        check(id(out.getItem()).equals("engine")&&grid.stream().allMatch(slot->slot.getItem().getCount()==16),"book respects pearl stack limit");
        for(var slot:grid)slot.set(ItemStack.EMPTY);
        inv.clearContent();
        var first=make("icbm");
        stamp(first,List.of(10L));
        var a=make("warhead");
        var b=make("warhead");
        stamp(a,List.of(2L));
        stamp(b,List.of(9L));
        grid.get(1).set(a);
        grid.get(3).set(b);
        grid.get(5).set(first);
        grid.get(6).set(make("guidance"));
        grid.get(8).set(make("guidance"));
        grid.get(7).set(new ItemStack(Items.NETHERITE_INGOT));
        menu.clicked(0,0,pick,p);
        var multi=menu.getCarried();
        check(id(multi).equals("mirv")&&amount(multi,0)==10&&amount(multi,1)==2&&amount(multi,2)==9,"grid preserves load order");
        menu.setCarried(ItemStack.EMPTY);
        inv.clearContent();
        grid.get(0).set(make("crystal").copyWithCount(64));
        grid.get(1).set(make("crystal").copyWithCount(3));
        for(int i=2;i<7;i++)grid.get(i).set(new ItemStack(Items.OBSIDIAN,5));
        grid.get(7).set(new ItemStack(Items.NETHER_STAR,5));
        menu.clicked(0,0,net.minecraft.world.inventory.ContainerInput.QUICK_MOVE,p);
        check(selected(p,"warhead").getCount()==3&&amount(selected(p,"warhead"),0)==2
            &&grid.get(0).getItem().getCount()==61&&grid.get(7).getItem().getCount()==2
            &&amount(out.getItem(),0)==1,"shift click stops when next payload changes");
        menu.clicked(0,0,pick,p);
        check(amount(menu.getCarried(),0)==1&&grid.get(0).getItem().getCount()==60,"next payload remains available");
        menu.setCarried(ItemStack.EMPTY);
        for(var slot:grid)slot.set(ItemStack.EMPTY);
        grid.get(0).set(make("crystal").copyWithCount(64));
        grid.get(1).set(make("crystal").copyWithCount(3));
        for(int i=2;i<7;i++)grid.get(i).set(new ItemStack(Items.OBSIDIAN));
        grid.get(7).set(new ItemStack(Items.NETHER_STAR));
        menu.clicked(0,0,pick,p);
        check(amount(menu.getCarried(),0)==2&&grid.get(0).getItem().getCount()==63
            &&grid.get(1).getItem().getCount()==2,"one canister per cell");
        for(var slot:grid)slot.set(ItemStack.EMPTY);
        grid.get(0).set(menu.getCarried());
        menu.setCarried(ItemStack.EMPTY);
        for(int i=1;i<9;i++)grid.get(i).set(make("crystal").copyWithCount(5));
        menu.clicked(0,0,pick,p);
        check(amount(menu.getCarried(),0)==10&&grid.get(8).getItem().getCount()==4,"eight loose additions");
        for(var slot:grid)slot.set(ItemStack.EMPTY);
        menu.setCarried(ItemStack.EMPTY);
        var bucket=new ItemStack(Items.WATER_BUCKET);
        net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,bucket,t->t.putLong("df_water",1234L));
        grid.get(0).set(bucket);
        grid.get(2).set(make("purifier"));
        grid.get(4).set(new ItemStack(Items.CHARCOAL,2));
        menu.clicked(0,0,pick,p);
        check(menu.getCarried().is(Items.WATER_BUCKET)&&!Water.untreated(menu.getCarried())
            &&grid.get(2).hasItem()&&grid.get(4).getItem().getCount()==1,"table filter keeps tool");
        menu.setCarried(ItemStack.EMPTY);
        p.closeContainer();
        check(has(p,"purifier"),"close returns purifier");
        check(run(p,"recipe coat")==1,"table armor pattern guide");
        inv.clearContent();
        var floor=home.east(2).below();
        var machine=floor.above();
        var old=w.getBlockState(floor);
        block(floor,Blocks.STONE);
        block(machine,Blocks.AIR);
        inv.setSelectedItem(make("centrifuge"));
        clickTop(floor);
        check(state.machines.contains(machine.asLong())&&w.getBlockState(machine).is(Blocks.BLAST_FURNACE)
            &&!has(p,"centrifuge"),"place centrifuge kit");
        inv.clearContent();
        inv.setItem(9,make("uranium").copyWithCount(5));
        inv.setItem(10,new ItemStack(Items.AMETHYST_SHARD,8));
        inv.setItem(11,new ItemStack(Items.BLAZE_POWDER,4));
        inv.setItem(12,new ItemStack(Items.DIRT));
        clickTop(machine);
        check(p.containerMenu instanceof Centrifuge,"opens centrifuge");
        var spin=(Centrifuge)p.containerMenu;
        var shiftSpin=net.minecraft.world.inventory.ContainerInput.QUICK_MOVE;
        spin.clicked(0,0,shiftSpin,p);
        spin.clicked(39,0,shiftSpin,p);
        check(spin.getSlot(0).getItem().getCount()==4&&inv.getItem(12).is(Items.DIRT),"guide locked and dirt refused");
        spin.clicked(36,0,shiftSpin,p);
        spin.clicked(37,0,shiftSpin,p);
        check(!state.batches.containsKey(machine.asLong())&&spin.getSlot(Centrifuge.INPUT).getItem().getCount()==5,"partial load");
        p.closeContainer();
        state.centrifuges.remove(machine.asLong());
        clickTop(machine);
        spin=(Centrifuge)p.containerMenu;
        spin.clicked(38,0,shiftSpin,p);
        check(state.batches.getOrDefault(machine.asLong(),0L)==w.getGameTime()+1200,"auto start restored inputs");
        check(spin.getSlot(Centrifuge.INPUT).getItem().getCount()==1&&!spin.getSlot(Centrifuge.OUTPUT).hasItem(),"surplus retained and no early collection");
        state.batches.put(machine.asLong(),w.getGameTime()+600);
        spin.broadcastChanges();
        check(spin.getSlot(Centrifuge.TIMER).getItem().getCount()==30&&spin.getSlot(Centrifuge.ARROW).getItem().is(Items.STAINED_GLASS_PANE.yellow()),"half progress");
        state.batches.put(machine.asLong(),w.getGameTime());
        spin.broadcastChanges();
        check(spin.getSlot(Centrifuge.OUTPUT).hasItem()&&spin.getSlot(Centrifuge.ARROW).getItem().is(Items.STAINED_GLASS_PANE.lime()),"ready");
        spin.clicked(Centrifuge.OUTPUT,0,shiftSpin,p);
        check(has(p,"crystal")&&!state.batches.containsKey(machine.asLong())&&!spin.getSlot(Centrifuge.OUTPUT).hasItem(),"collect from menu");
        check(refine(p)==0,"cannot collect twice");
        supply("crystal");
        check(refine(p)==1,"command works alongside surplus");
        p.closeContainer();
        state.centrifuges.remove(machine.asLong());
        clickTop(machine);
        spin=(Centrifuge)p.containerMenu;
        check(spin.m.reserved.stream().mapToInt(ItemStack::getCount).sum()==16,"active inputs saved");
        check(BlastDrops.remove(w,machine,w.getBlockState(machine),3)&&!state.batches.containsKey(machine.asLong()),"broken machine cancels timer");
        check(!spin.stillValid(p)&&!state.centrifugeSlots.containsKey(machine.asLong())&&!state.machines.contains(machine.asLong()),"broken machine cleared");
        p.closeContainer();
        w.setBlockAndUpdate(floor,old);
        inv.clearContent();
        var center=home.east(3);
        var saved=new HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
        for(var q:BlockPos.betweenClosed(center.offset(-1,0,-1),center.offset(1,0,1))){
            saved.put(q.immutable(),w.getBlockState(q));
            saved.put(q.below(),w.getBlockState(q.below()));
            block(q,Blocks.AIR);
            block(q.below(),Blocks.STONE);
        }
        inv.setSelectedItem(make("pad"));
        clickTop(center.below());
        check(w.getBlockState(center).isAir()&&has(p,"pad"),"a controller alone cannot build a pad");
        for(var q:BlockPos.betweenClosed(center.offset(-1,0,-1),center.offset(1,0,1)))
            if(!q.equals(center))block(q,Blocks.POLISHED_BLACKSTONE);
        block(center.north(),Blocks.BLACKSTONE);
        clickTop(center.below());
        check(has(p,"pad")&&!Sites.pad(w,center),"wrong ring material rejected");
        block(center.north(),Blocks.POLISHED_BLACKSTONE);
        clickTop(center.below());
        check(Sites.pad(w,center)&&!has(p,"pad"),"install controller in ring");
        inv.setSelectedItem(make("missile"));
        clickTop(center);
        check(p.containerMenu instanceof Launcher.Menu,"pad opens loading slot");
        p.containerMenu.clicked(54+inv.getSelectedSlot(),0,shiftSpin,p);
        p.closeContainer();
        check(!has(p,"missile")&&state.mounted.containsKey(center.asLong()),"mounted one missile");
        state.mounts.remove(center.asLong());
        check(id(Launcher.at(w,center).getItem(0)).equals("missile"),"restore mounted stack");
        check(run(p,"launch missile 500 low 500")==0,"cannot bypass computer");
        var terminal=center.south(2);
        block(terminal.below(),Blocks.STONE);
        block(terminal,Blocks.AIR);
        inv.setSelectedItem(make("computer"));
        clickTop(terminal.below());
        check(center.equals(PadLink.find(w,terminal)),"direct pad link");
        clickTop(terminal);
        var console=LaunchPanel.sessions.get(p);
        check(console!=null&&console.pos.equals(center),"computer linked");
        check(console.title().contains("Standard missile")&&console.summary.contains("2,048 blocks")
            &&console.summary.contains("3 kg U-235"),"standard missile readout");
        check(run(p,"panel "+console.token+" world")==1&&console.chart.step()>10000,"world overview");
        check(run(p,"panel "+console.token+" home")==1&&run(p,"panel "+console.token+" pick 2 1")==1,"map selection");
        check(run(p,"panel "+console.token+" in")==1&&console.chart.step()==4,"map zoom");
        String marked=console.targets[0];
        var prior=console.chart;
        check(run(p,"panel "+console.token+" pan -3 2")==1&&console.chart.equals(prior.pick(-3,2))
            &&marked.equals(console.targets[0]),"drag pans independently of target");
        check(run(p,"panel "+console.token+" mode")==1&&console.pan
            &&run(p,"panel "+console.token+" pick 1 1")==1&&marked.equals(console.targets[0]),"browse leaves target intact");
        check(run(p,"panel "+console.token+" out")==1&&console.chart.step()==8
            &&run(p,"panel "+console.token+" mode")==1&&!console.pan,"zoom out and restore marking");
        check(run(p,"panel "+console.token+" view 123 -45 2")==1
            &&console.chart.equals(new WorldChart(123,-45,2))&&marked.equals(console.targets[0]),"viewport preserves target");
        check(run(p,"panel "+console.token+" view 123 -45 0")==1&&console.chart.step()==2,"reject zero zoom");
        check(run(p,"panel "+console.token+" mark 124 -46 2")==1
            &&console.targets[0].equals("124 low -46"),"mark at pointer");
        String priorToken=console.token;
        check(run(p,"panel "+priorToken+" review 1000 999 1000")==0&&LaunchPanel.sessions.get(p)==console
            &&console.plan==null&&!priorToken.equals(console.token)&&console.targets[0].equals("124 low -46"),
            "invalid altitude preserves review session without arming");
        check(targetProblem(p,new BlockPos(1000,999,1000),1400,65536,0).startsWith("Y 999"),"altitude error distinct from range");
        check(targetProblem(p,new BlockPos(65536,100,1),Math.hypot(65536,1),65536,0).contains("Maximum"),"diagonal range error");
        check(run(p,"panel "+console.token+" review 1000 100 1000")==1,"preview does not launch");
        String confirm="panel "+console.token+" confirm";
        block(center.east(),Blocks.AIR);
        check(run(p,confirm)==0&&state.mounted.containsKey(center.asLong()),"broken ring blocks confirmation");
        block(center.east(),Blocks.POLISHED_BLACKSTONE);
        check(run(p,confirm)==0,"stale confirmation rejected");
        clickTop(terminal);
        var again=LaunchPanel.sessions.get(p);
        check(run(p,"panel "+again.token+" review 1200 high 0")==1,"repair allows review");
        var mount=Launcher.at(w,center);
        mount.take();
        var mixed=make("mirv");
        stamp(mixed,List.of(3L,4L,5L));
        mount.setItem(0,mixed);
        mount.commit();
        check(run(p,"panel "+again.token+" confirm")==0,"changed missile blocks confirmation");
        clickTop(terminal);
        var multiple=LaunchPanel.sessions.get(p);
        check(multiple.title().contains("3 warheads")&&multiple.summary.contains("49,152 blocks")
            &&multiple.summary.contains("12 kg U-235")&&java.util.Arrays.equals(multiple.loads,new long[]{3,4,5}),"MIRV mass and range");
        check(run(p,"panel "+multiple.token+" next")==1&&multiple.configuration().contains("§eTarget 2 §f4 kg"),"active payload highlighted");
        check(run(p,"panel "+multiple.token+" review 1200 high 0 1300 100 20 1400 low 40")==1,"review three targets");
        check(run(p,"panel "+multiple.token+" edit")==1,"edit leaves missile intact");
        check(run(p,"panel "+multiple.token+" review 1200 high 0 1300 100 20 1400 low 40")==1,"review before disconnect");
        String detached="panel "+multiple.token+" confirm";
        block(terminal,Blocks.AIR);
        check(run(p,detached)==0&&state.mounted.containsKey(center.asLong()),"unplugged computer cannot launch");
        check(!state.computers.contains(terminal.asLong()),"computer removed");
        block(center,Blocks.AIR);
        check(!state.mounted.containsKey(center.asLong())&&!state.pads.contains(center.asLong())&&!LaunchPanel.sessions.containsKey(p),"removing controller unregisters pad");
        saved.forEach((q,s)->w.setBlockAndUpdate(q,s));
        inv.clearContent();
    }
    void loadPad(BlockPos hub,String key){
        var stack=selected(p,key);
        var mount=Launcher.at(w,hub);
        check(mount.isEmpty()&&!stack.isEmpty(),"load "+key);
        mount.setItem(0,stack.split(1));
        mount.commit();
    }
    void clickTop(BlockPos q){
        var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(q).add(0,.5,0),Direction.UP,q,false);
        p.gameMode.useItemOn(p,w,p.getMainHandItem(),net.minecraft.world.InteractionHand.MAIN_HAND,hit);
    }
    void testWater(){
        var saved=state.zones;
        state.zones=new Fallout();
        var pool=p.blockPosition().above(12);
        var farm=pool.east(6);
        long now=w.getGameTime();
        try{
            p.getInventory().clearContent();
            block(pool,Blocks.WATER);
            for(int i=1;i<=3;i++)w.setBlock(pool.east(i),Blocks.WATER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,i),2);
            block(farm,Blocks.FARMLAND);
            block(farm.above(),Blocks.WHEAT);
            check(Water.irrigation(w,farm.above(),now)==0,"clean stream irrigation");
            AshLayers.wet(pool,now,36);
            double r=AshLayers.water(w,pool,now);
            check(Water.carried(w,pool.east(3),now)==r,"dirty water moves downstream");
            check(Water.irrigation(w,farm.above(),now)==r&&Wildlife.suppress(w,farm.above()),"contaminated stream blocks growth");
            var wheat=Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE,7);
            var harvest=net.minecraft.world.level.block.Block.getDrops(wheat,w,farm.above(),null,p,ItemStack.EMPTY);
            check(harvest.stream().anyMatch(s->id(s).equals("tainted")),"unsafe wheat harvest");
            check(harvest.stream().noneMatch(s->s.is(Items.WHEAT)),"unsafe wheat cannot make bread");
            for(var item:List.of(Items.COD,Items.SALMON,Items.TROPICAL_FISH,Items.PUFFERFISH)){
                var fish=Water.catchItem(w,pool.above(),new ItemStack(item));
                check(id(fish).equals("tainted")&&!fish.has(DataComponents.FOOD)&&!fish.has(DataComponents.CONSUMABLE),"unsafe fish "+item);
            }
            var treasure=new ItemStack(Items.NAME_TAG);
            check(Water.catchItem(w,pool,treasure)==treasure,"fishing treasure intact");
            var rod=new ItemStack(Items.FISHING_ROD);
            p.setItemSlot(EquipmentSlot.MAINHAND,rod);
            var nibble=net.minecraft.world.entity.projectile.FishingHook.class.getDeclaredField("nibble");
            nibble.setAccessible(true);
            boolean caught=false;
            for(int i=0;i<12&&!caught;i++){
                var hook=new net.minecraft.world.entity.projectile.FishingHook(p,w,0,0);
                hook.snapTo(new Point(pool).center(),0,0);
                w.addFreshEntity(hook);
                nibble.setInt(hook,12);
                hook.retrieve(rod);
                for(var drop:w.getEntities(EntityTypes.ITEM,hook.getBoundingBox().inflate(1),e->true)){
                    if(id(drop.getItem()).equals("tainted"))caught=true;
                    drop.discard();
                }
            }
            check(caught,"reeled fish inedible");
            block(pool.east(),Blocks.STONE);
            check(Water.carried(w,pool.east(3),now)==0,"dam isolates flow");
            var bucket=((net.minecraft.world.level.block.LiquidBlock)Blocks.WATER).pickupBlock(p,w,pool,w.getBlockState(pool));
            check(bucket.is(Items.WATER_BUCKET)&&Water.sample(bucket)!=0&&w.getBlockState(pool).isAir(),"scoop unsafe source");
            var target=pool.west(2);
            var item=(BucketItem)Items.WATER_BUCKET;
            check(item.emptyContents(p,w,target,null),"pour water bucket");
            item.checkExtraContent(p,w,bucket,target);
            check(AshLayers.water(w,target,now)==r,"bucket carries activity");
            block(target,Blocks.AIR);
            block(target,Blocks.OAK_SLAB);
            check(item.emptyContents(p,w,target,null),"waterlog slab");
            item.checkExtraContent(p,w,bucket,target);
            var wet=((net.minecraft.world.level.block.SimpleWaterloggedBlock)Blocks.OAK_SLAB).pickupBlock(p,w,target,w.getBlockState(target));
            check(Water.untreated(wet)&&AshLayers.waterSample(target)==0,"waterlogged slab retains bucket contamination");
            block(target,Blocks.AIR);
            p.setItemSlot(EquipmentSlot.MAINHAND,bucket);
            block(target,Blocks.CAULDRON);
            var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(target),Direction.UP,target,false);
            check(w.getBlockState(target).useItemOn(bucket,w,p,net.minecraft.world.InteractionHand.MAIN_HAND,hit)
                ==net.minecraft.world.InteractionResult.FAIL&&w.getBlockState(target).is(Blocks.CAULDRON),"cauldron rejects untreated bucket");
            block(target,Blocks.AIR);
            check(run(p,"purify")==0&&Water.sample(bucket)!=0,"purifier required");
            give(p,"purifier");
            check(run(p,"purify")==0&&Water.sample(bucket)!=0,"charcoal required");
            p.getInventory().add(new ItemStack(Items.CHARCOAL));
            check(run(p,"purify")==1&&has(p,"purifier")&&Water.sample(bucket)==0,"filter reusable");
            check(run(p,"purify")==0,"clean bucket rejected");
            block(target,Blocks.AIR);
            item.emptyContents(p,w,target,null);
            item.checkExtraContent(p,w,bucket,target);
            check(AshLayers.water(w,target,now)==0&&Water.catchItem(w,target,new ItemStack(Items.COD)).is(Items.COD),"purified pond and catch");
            AshLayers.wet(target,now-20000,2);
            var aged=Water.scoop(w,target);
            double actual=AshLayers.water(w,target,now);
            check(Math.abs(AshLayers.activity(Water.sample(aged),now)-actual)<actual*.0001,"bucket preserves fractional contamination");
            check(Math.abs(AshLayers.activity(Water.sample(aged),now+24000)-actual/2)<actual*.0001,"bucket remains on decay clock");
            block(target,Blocks.AIR);
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
        finally{
            for(int i=0;i<=6;i++){block(pool.east(i).above(),Blocks.AIR);block(pool.east(i),Blocks.AIR);}
            state.zones=saved;
            p.getInventory().clearContent();
        }
    }
    void testAshEcology(){
        var saved=state.zones;
        long now=w.getGameTime();
        var q=ashBase.north(9).above();
        var pool=q.east(5);
        var cow=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        var v=new Point(q).center();
        cow.snapTo(v,0,0);
        cow.tickCount=Math.floorMod(-cow.getId(),20);
        try{
            state.zones=new Fallout();
            state.zones.add(new Zone(new Point(q.west(400)),now-500,3));
            block(q.below(),Blocks.STONE);
            block(pool.below(),Blocks.STONE);
            block(pool,Blocks.WATER);
            block(pool.above(2),Blocks.GLASS);
            block(q.above(2),Blocks.GLASS);
            float hp=cow.getHealth();
            Wildlife.tick(cow);
            check(cow.getHealth()==hp&&!Wildlife.suppress(w,q),"roof protects livestock and plants from falling ash");
            check(AshLayers.water(w,pool,now)==0,"covered water stays clean");
            block(pool.above(2),Blocks.AIR);
            block(q.above(2),Blocks.AIR);
            check(Effects.field(v,now)==0&&Wildlife.blocked(EntityTypes.COW,w,EntitySpawnReason.NATURAL,q),
                "ash closes habitat outside primary field");
            check(Wildlife.suppress(w,q),"dense ash stops growth");
            var wheat=q.west(2);
            block(wheat.below(),Blocks.FARMLAND);
            block(wheat,Blocks.WHEAT);
            check(!BoneMealItem.growCrop(new ItemStack(Items.BONE_MEAL),w,wheat),"ash blocks fertilizing wheat");
            block(wheat.above(2),Blocks.GLASS);
            check(BoneMealItem.growCrop(new ItemStack(Items.BONE_MEAL),w,wheat),"protected wheat grows in ash storm");
            block(wheat.above(2),Blocks.AIR);
            Wildlife.tick(cow);
            check(cow.getHealth()<hp&&!Wildlife.tainted(cow,now),"ash hurts animals before meat threshold");
            Wildlife.tick(cow);
            cow.snapTo(v.add(0,0,500),0,0);
            check(Wildlife.tainted(cow,now)&&!Wildlife.tainted(cow,now+24000),"animal carries dose away and recovers");
            cow.snapTo(v,0,0);
            AshLayers.rainOnWater(w,pool.getX(),pool.getZ(),now);
            check(AshLayers.waterSample(pool)!=0,"ash sweep records exposed water");
            state.zones.clear();
            var beef=cow.spawnAtLocation(w,new ItemStack(Items.BEEF,2));
            check(id(beef.getItem()).equals("tainted")&&beef.getItem().getCount()==2,"tainted meat after ash clears");
            beef.discard();
            double wet=AshLayers.water(w,pool,now);
            check(wet>Effects.TRACE&&AshLayers.water(w,pool,now+24000)==wet/2,"water activity persists and halves");
            check(irradiated(w,pool)&&!irradiated(w,q),"contaminated water is local");
            block(pool,Blocks.AIR);
            block(pool,Blocks.WATER);
            check(AshLayers.water(w,pool,now)==0,"fresh water after replacement");
            check(AshLayers.settle(w,q.getX(),q.getZ(),now,36),"ecology deposit");
            check(Wildlife.suppress(w,q)&&Wildlife.blocked(EntityTypes.COW,w,EntitySpawnReason.NATURAL,q),"ground ash affects crops and spawning");
            cow.damageCooldownTime=0;
            hp=cow.getHealth();
            Wildlife.tick(cow);
            check(cow.getHealth()<hp,"ground ash damages livestock");
            check(AshLayers.deposits(w,v.add(-2,0,0),now)>Effects.TRACE,"nearby deposit crosses packed row");
            block(q,Blocks.AIR);
            check(AshLayers.settle(w,q.getX(),q.getZ(),now-36000,36),"aged ash deposit");
            int paused=0;
            for(int i=0;i<128;i++)if(Wildlife.suppressAt(w,q,now+i))paused++;
            check(paused>0&&paused<128,"light ash slows growth");
            block(q,Blocks.AIR);
            check(!Wildlife.suppress(w,q)&&!Wildlife.blocked(EntityTypes.COW,w,EntitySpawnReason.NATURAL,q),"cleanup reopens habitat");
            AshLayers.wet(pool,now,24);
            block(pool.below(),Blocks.WATER);
            check(AshLayers.water(w,pool.below(),now)==AshLayers.water(w,pool,now),"submerged water reads exposed column");
            block(pool.below(),Blocks.GLASS);
            block(pool.below(2),Blocks.WATER);
            check(AshLayers.water(w,pool.below(2),now)==0,"sealed lower source isolated");
            block(pool.below(2),Blocks.AIR);
            check(state.animalDose.containsKey(cow.getUUID()),"animal history present");
            cow.discard();
            check(!state.animalDose.containsKey(cow.getUUID()),"discard removes animal dose");
            state.animalDose.put(new java.util.UUID(0,38),new Wildlife.Dose(2,now));
        }finally{
            state.zones=saved;
            state.animalDose.remove(cow.getUUID());
            cow.discard();
        }
    }
    void testWildlife(){
        var saved=state.zones;
        state.zones=new Fallout();
        var q=home.north(4).above(15);
        var point=new Point(q);
        var soil=w.getBlockState(q.below());
        block(q.below(),Blocks.GRASS_BLOCK);
        var natural=EntitySpawnReason.NATURAL;
        var gen=EntitySpawnReason.CHUNK_GENERATION;
        var cow=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        cow.snapTo(point.center(),0,0);
        cow.tickCount=Math.floorMod(-cow.getId(),20);
        float hp=cow.getHealth();
        long now=w.getGameTime();
        try{
            check(SpawnPlacements.checkSpawnRules(EntityTypes.COW,w,natural,q,w.getRandom()),"clean grass permits cow spawn");
            state.zones.add(new Zone(point,now,3));
            Wildlife.publish(state.zones);
            check(!SpawnPlacements.checkSpawnRules(EntityTypes.COW,w,natural,q,w.getRandom()),"radiation blocks natural placement");
            check(!SpawnPlacements.checkSpawnRules(EntityTypes.COW,w,gen,q,w.getRandom()),"radiation blocks generated herds");
            var chunk=w.getChunkAt(q);
            var pos=chunk.getPos();
            var lookup=ChunkMap.class.getDeclaredMethod("getVisibleChunkIfPresent",long.class);
            lookup.setAccessible(true);
            var holder=(GenerationChunkHolder)lookup.invoke(w.getChunkSource().chunkMap,pos.pack());
            var cache=net.minecraft.util.StaticCache2D.<GenerationChunkHolder>create(pos.x(),pos.z(),0,(x,z)->holder);
            var step=net.minecraft.world.level.chunk.status.ChunkPyramid.GENERATION_PYRAMID
                .getStepTo(net.minecraft.world.level.chunk.status.ChunkStatus.SPAWN);
            var region=new WorldGenRegion(w,cache,step,chunk);
            check(!region.addFreshEntity(cow),"structure animal rejected during generation");
            var cats=new net.minecraft.world.entity.npc.CatSpawner();
            var spawn=cats.getClass().getDeclaredMethod("spawnCat",BlockPos.class,ServerLevel.class,boolean.class);
            spawn.setAccessible(true);
            var box=cow.getBoundingBox().inflate(2);
            spawn.invoke(cats,q,w,true);
            check(w.getEntities(EntityTypes.CAT,box,e->true).isEmpty(),"village cat blocked");
            check(Wildlife.blocked(EntityTypes.COW,region,gen,q),"generation reads published grid");
            for(var type:List.of(EntityTypes.COD,EntityTypes.BAT,EntityTypes.BEE,EntityTypes.AXOLOTL))
                check(Wildlife.blocked(type,w,natural,q),"blocked wildlife "+type);
            check(!Wildlife.blocked(EntityTypes.ZOMBIE,w,natural,q)
                &&!Wildlife.blocked(EntityTypes.VILLAGER,w,natural,q),"monsters and villagers unaffected");
            check(!Wildlife.blocked(EntityTypes.COW,w,EntitySpawnReason.BREEDING,q)
                &&!Wildlife.blocked(EntityTypes.COW,w,EntitySpawnReason.COMMAND,q),"deliberate animal creation allowed");
            check(!Wildlife.blocked(EntityTypes.COW,w,EntitySpawnReason.SPAWN_ITEM_USE,q)
                &&!Wildlife.blocked(EntityTypes.COW,w,EntitySpawnReason.SPAWNER,q),"manual spawn sources preserved");
            check(!Wildlife.blocked(EntityTypes.COW,w,natural,q.east(200)),"animals outside fallout");
            cow.tickCount++;
            cow.baseTick();
            check(cow.getHealth()==hp,"no animal damage between samples");
            cow.tickCount--;
            cow.baseTick();
            check(cow.getHealth()==hp-1,"animal radiation at center");
            cow.setHealth(hp);
            cow.damageCooldownTime=0;
            cow.snapTo(point.center().add(60,0,0),0,0);
            cow.baseTick();
            check(cow.getHealth()>hp-1&&cow.getHealth()<hp,"weaker radiation damage at distance");
            cow.damageCooldownTime=0;
            cow.snapTo(point.center().add(200,0,0),0,0);
            float after=cow.getHealth();
            cow.baseTick();
            check(cow.getHealth()==after,"animal exposure stops on exit");
            state.zones.add(new Zone(point,now,3,Effects.TRACE,false));
            check(Wildlife.blocked(EntityTypes.COW,w,natural,q),"overlap keeps habitat closed");
            state.zones.removeFirst();
            Wildlife.publish(state.zones);
            check(SpawnPlacements.checkSpawnRules(EntityTypes.COW,w,natural,q,w.getRandom())
                &&!Wildlife.blocked(EntityTypes.COW,region,gen,q),"spawns resume at trace threshold");
            cow.snapTo(point.center(),0,0);
            cow.setHealth(hp);
            cow.damageCooldownTime=0;
            cow.baseTick();
            check(cow.getHealth()==hp,"trace reading cannot hurt animal");
            spawn.invoke(cats,q,w,true);
            var spawned=w.getEntities(EntityTypes.CAT,box,e->true);
            check(spawned.size()==1,"village cat returns after decay");
            spawned.getFirst().discard();
        }catch(ReflectiveOperationException ex){
            throw new AssertionError(ex);
        }finally{
            state.zones=saved;
            Wildlife.publish(saved);
            w.setBlockAndUpdate(q.below(),soil);
        }
    }
    void testDecay(){
        var zones=state.zones;
        var location=new Point(-512,65,512);
        var v=location.center();
        long now=w.getGameTime(),previous=0;
        for(long kg:new long[]{1,3,48,200,10000}){
            var c=Charge.of(kg);
            long half=c.halfLife();
            check(half>previous,"longer half-life "+kg);
            previous=half;
            state.zones=new Fallout();
            var z=new Zone(location,now,kg);
            state.zones.add(z);
            for(int halves:new int[]{0,1,2,8,19,60}){
                long t=now+halves*half;
                double expected=Math.scalb(1.,-halves);
                check(Effects.field(v,t)==expected&&Effects.field(v.add(-c.fallout*.5,0,0),t)==expected*.5,
                    "exponential decay across cell boundary "+kg+" at "+halves);
            }
            long edge=now+18*half;
            check(Effects.hazard(v,edge)>0&&Effects.hazard(v.add(c.fallout*.5,0,0),edge)==0,
                "trace boundary recedes "+kg);
            check(Effects.hazard(v,edge+half)==0&&Effects.field(v,edge+half)>0
                &&Effects.field(v,Long.MAX_VALUE)>0,"old strike remains detectable "+kg);
            check(state.zones.weather(edge).isEmpty()&&state.zones.size()==1,"ash ends independently "+kg);
            check(!Sickness.rate(Effects.field(v,Long.MAX_VALUE)).equals(Sickness.rate(0)),"trace display "+kg);
        }
        check(Charge.of(3).halfLife()==72000&&Charge.of(3).ashDuration()==18000,"default decay and fifteen minute ash");
        String json=gson.toJson(state.zones);
        state.zones=gson.fromJson(json,Fallout.class);
        check(Effects.field(v,now+previous)==.5&&!state.zones.migrate(now),"rebuild fallout grid from save");
        state.zones.clear();
        state.zones.add(new Zone(location,now-36000,3,0,false));
        state.zones.add(new Zone(location,now-72000,3,0,false));
        check(state.zones.migrate(now)&&state.zones.size()==1&&Effects.field(v,now)==.5
            &&Math.abs(Effects.field(v,now+72000)-.25)<1e-12,"legacy zone preserves reading then halves");
        check(state.zones.weather(now).isEmpty(),"upgrade never restarts old ash");
        state.zones=gson.fromJson("[{\"at\":{\"x\":1,\"y\":2,\"z\":3},\"born\":0}]",Fallout.class);
        check(state.zones.migrate(36000)&&state.zones.getFirst().peak(36000)==.5,"legacy save without mass or decay data");
        state.zones=zones;
    }
    List<ItemEntity> debris(BlockPos at){
        var items=new ArrayList<ItemEntity>();
        for(var e:w.getAllEntities())if(e instanceof ItemEntity item&&item.isAlive()&&item.distanceToSqr(Vec3.atCenterOf(at))<100)
            items.add(item);
        return items;
    }
    int dropped(BlockPos at,Item item){
        return debris(at).stream().map(ItemEntity::getItem).filter(s->s.is(item)).mapToInt(ItemStack::getCount).sum();
    }
    static final BlockPos recoveryChest=impact.pos().offset(3,74,3);
    void testSalvage(){
        var q=p.blockPosition().above(15);
        check(w.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(q)),"salvage fixture ticking");
        BlastDrops.begin(true);
        try{
            for(int i=0;i<133;i++)BlastDrops.collect(w,q,new ItemStack(Items.DIRT));
            BlastDrops.collect(w,q,make("uranium"));
        }finally{BlastDrops.flush(w);}
        var chunk=ChunkPos.containing(q);
        check(dropped(q,Items.DIRT)==0&&state.debris.get(chunk.pack()).stacks.getFirst().count==133,"remote material held without spawning entities");
        check(debris(q).stream().anyMatch(e->id(e.getItem()).equals("uranium")),"custom loot bypasses material reserve");
        var restoredDrops=new Store(data.parts()).contents.debris;
        check(restoredDrops.get(chunk.pack()).stacks.getFirst().count==133,"salvage survives serialization");
        state.debris=restoredDrops;
        for(int i=1;i<=3;i++){
            check(BlastDrops.releaseAt(w,chunk)&&dropped(q,Items.DIRT)==Math.min(133,64*i),"one stack per salvage release "+i);
        }
        check(!BlastDrops.releaseAt(w,chunk)&&state.debris.isEmpty(),"no duplicate salvage");
        BlastDrops.reserve(w,q,new ItemStack(Items.DIRT));
        BlastDrops.expire(w.getGameTime()+BlastDrops.LIFETIME-1);
        check(!state.debris.isEmpty(),"retain unexpired debris");
        BlastDrops.expire(w.getGameTime()+BlastDrops.LIFETIME);
        check(state.debris.isEmpty(),"expire old debris without loading chunks");
        var dirt=new ItemStack(Items.DIRT);
        for(int i=0;i<=BlastDrops.MAX_CHUNKS;i++)
            BlastDrops.reserve(w,q.east(i*16),dirt);
        check(state.debris.size()==BlastDrops.MAX_CHUNKS&&!state.debris.containsKey(chunk.pack()),"evict oldest remote debris at limit");
        state.debris.clear();
        debris(q).forEach(ItemEntity::discard);
    }
    void testBlastDrops(){
        var q=recoveryChest;
        var rotor=q.above(2);
        block(rotor,Blocks.BLAST_FURNACE);
        state.machines.add(rotor.asLong());
        var machine=Centrifuge.machine(w,rotor);
        machine.setItem(0,make("uranium").copyWithCount(5));
        machine.setItem(1,new ItemStack(Items.AMETHYST_SHARD,8));
        machine.setItem(2,new ItemStack(Items.BLAZE_POWDER,4));
        machine.commit();
        var prior=new HashSet<>(debris(rotor));
        BlastDrops.remove(w,rotor,w.getBlockState(rotor),3);
        int returned=0;
        for(var drop:debris(rotor)){
            if(prior.contains(drop))continue;
            if(!drop.getItem().is(Items.BLAST_FURNACE)&&drop.isPermanentlyInvulnerable())returned+=drop.getItem().getCount();
            drop.discard();
        }
        check(returned==17,"broken machine returns active and staged inputs once, protected count "+returned);
        w.getChunk(q.getX()>>4,q.getZ()>>4);
        block(q,Blocks.CHEST);
        var chest=(ChestBlockEntity)w.getBlockEntity(q);
        var named=new ItemStack(Items.DIAMOND,53);
        named.set(DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("Reserve"));
        chest.setItem(0,named.copy());
        chest.setItem(26,make("counter"));
        var scan=new Scour(new Point(q),100,0);
        check(scan.strip(w,q.getX(),q.getZ())>0&&w.getBlockState(q).isAir(),"sweep removes chest");
        check(dropped(q,Items.CHEST)==1&&dropped(q,Items.DIAMOND)==53,"one chest and complete inventory");
        var items=debris(q);
        check(items.stream().anyMatch(e->id(e.getItem()).equals("counter"))
            &&items.stream().filter(e->e.getItem().is(Items.DIAMOND)).allMatch(e->ItemStack.isSameItemSameComponents(e.getItem(),named)),
            "custom items and names survive a chest spill");
        for(var e:items){
            e.hurtServer(w,w.damageSources().inFire(),10);
            e.hurtServer(w,w.damageSources().explosion(null,null),20);
        }
        check(items.stream().allMatch(e->e.isAlive()&&e.isPermanentlyInvulnerable()),"chest drops survive fire and explosions");
        check(items.stream().filter(e->!e.getItem().is(Items.CHEST)).allMatch(e->e.getAge()==Short.MIN_VALUE),
            "stored items do not time out before recovery");
        items.forEach(ItemEntity::discard);
        var left=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE,ChestType.LEFT);
        w.setBlock(q,left,2);
        w.setBlock(q.east(),left.setValue(ChestBlock.TYPE,ChestType.RIGHT),2);
        ((ChestBlockEntity)w.getBlockEntity(q)).setItem(0,new ItemStack(Items.EMERALD,7));
        ((ChestBlockEntity)w.getBlockEntity(q.east())).setItem(0,new ItemStack(Items.EMERALD,13));
        var saved=w.getBlockState(q);
        check(BlastDrops.remove(w,q,saved,3)&&!BlastDrops.remove(w,q,saved,3)
            &&dropped(q,Items.EMERALD)==7&&((ChestBlockEntity)w.getBlockEntity(q.east())).getItem(0).getCount()==13,
            "double chest only spills the destroyed half once");
        check(BlastDrops.remove(w,q.east(),w.getBlockState(q.east()),3)&&dropped(q,Items.EMERALD)==20
            &&dropped(q,Items.CHEST)==2,"both chest halves accounted for");
        debris(q).forEach(ItemEntity::discard);
        var drops=w.getGameRules().get(GameRules.BLOCK_DROPS);
        try{
            w.getGameRules().set(GameRules.BLOCK_DROPS,false,w.getServer());
            block(q,Blocks.TRAPPED_CHEST);
            ((ChestBlockEntity)w.getBlockEntity(q)).setItem(3,new ItemStack(Items.COAL,16));
            BlastDrops.remove(w,q,w.getBlockState(q),3);
            check(dropped(q,Items.COAL)==16&&dropped(q,Items.TRAPPED_CHEST)==0,"disabled material drops preserve stored items");
        }finally{w.getGameRules().set(GameRules.BLOCK_DROPS,drops,w.getServer());}
        debris(q).forEach(ItemEntity::discard);
        BlastDrops.begin();
        try{
            for(int i=0;i<133;i++){
                block(q,Blocks.OAK_PLANKS);
                BlastDrops.remove(w,q,w.getBlockState(q),2);
            }
            for(int i=0;i<9;i++){
                block(q,i==0?Blocks.HAY_BLOCK:Blocks.GLASS);
                Shockwave.strike(w,new Point(q),30,q,new int[]{i});
            }
        }finally{BlastDrops.flush(w);}
        check(dropped(q,Items.OAK_PLANKS)==133&&debris(q).stream().filter(e->e.getItem().is(Items.OAK_PLANKS)).count()==3,
            "debris stacks conserve 133 planks in three entities");
        check(dropped(q,Items.GLASS)==8&&dropped(q,Items.HAY_BLOCK)==1,"wave drops with or without break particles");
        check(debris(q).stream().noneMatch(ItemEntity::isPermanentlyInvulnerable),"ordinary material drops stay vulnerable");
        debris(q).forEach(ItemEntity::discard);
        // Catch the normal sideways scatter so the restart check can use the same search box.
        for(var floor:BlockPos.betweenClosed(q.offset(-2,-1,-2),q.offset(2,-1,2)))block(floor,Blocks.BEDROCK);
        block(q,Blocks.CHEST);
        ((ChestBlockEntity)w.getBlockEntity(q)).setItem(26,new ItemStack(Items.AMETHYST_SHARD,47));
        var crater=new Blast(new Point(q),3);
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)w.getChunk((q.getX()>>4)+x,(q.getZ()>>4)+z);
        crater.cursor=Blast.offsets.size()-1;
        check(crater.step(w)&&w.getBlockState(q).isAir()&&dropped(q,Items.CHEST)==1
            &&dropped(q,Items.AMETHYST_SHARD)==47,"crater spills chest and contents");
    }
    void testBuildings(){
        var at=new BlockPos(-2464,220,2016);
        for(int x=0;x<=112;x+=16)w.getChunk((at.getX()+x)>>4,at.getZ()>>4);
        var materials=List.of(Blocks.OAK_PLANKS,Blocks.STONE_BRICKS,Blocks.IRON_BLOCK);
        int[][] expected={{4,2,1},{2,1,0},{0,0,0},{2,1,0},{1,0,0},{0,0,0}};
        int row=0;
        for(int height:new int[]{0,56})for(int distance:new int[]{20,60,92}){
            var scan=new Scour(new Point(at.above(height)),100,0);
            for(int m=0;m<3;m++){
                var top=at.east(distance).south(m);
                var material=materials.get(m);
                for(int i=0;i<4;i++)block(top.below(i),material);
                for(int i=4;i<=11;i++)block(top.below(i),Blocks.DIRT);
                int edits=scan.strip(w,top.getX(),top.getZ());
                int lost=expected[row][m];
                boolean intact=edits>=lost;
                for(int i=0;i<4;i++)intact&=w.getBlockState(top.below(i)).is(i<lost?Blocks.AIR:material);
                check(intact&&(lost==4||w.getBlockState(top.below(4)).is(Blocks.DIRT)),
                    material+" distance "+distance+" height "+height+" lost "+lost+" edits "+edits);
            }
            row++;
        }
        var scan=new Scour(new Point(at),100,0);
        var top=at.east(92).south(5);
        for(int i=0;i<4;i++)block(top.below(i),Blocks.IRON_BLOCK);
        block(top.below(5),Blocks.OBSIDIAN);
        block(top.below(6),Blocks.DIRT);
        check(scan.strip(w,top.getX(),top.getZ())==4&&w.getBlockState(top).isAir()
            &&w.getBlockState(top.below(3)).isAir()&&w.getBlockState(top.below(5)).is(Blocks.OBSIDIAN)
            &&w.getBlockState(top.below(6)).is(Blocks.DIRT),"unsupported wall falls above protected foundation");
        var roof=at.east(88).south(10);
        for(int i=0;i<=4;i++)block(roof.east(i),Blocks.STONE_BRICKS);
        for(int i=1;i<=3;i++)block(roof.east(4).below(i),Blocks.STONE_BRICKS);
        block(roof.east(4).below(4),Blocks.STONE);
        check(scan.strip(w,roof.getX(),roof.getZ())==0&&w.getBlockState(roof).is(Blocks.STONE_BRICKS),
            "four-block roof span reaches wall on stone over a cave");
        check(scan.strip(w,roof.getX()+4,roof.getZ())==0,"stone footing shields wall from gap below ground");
        block(roof.below(4),Blocks.GRASS_BLOCK);
        block(roof.below(3),Blocks.SHORT_GRASS);
        check(scan.strip(w,roof.getX(),roof.getZ())==2&&w.getBlockState(roof).is(Blocks.STONE_BRICKS)
            &&w.getBlockState(roof.below(3)).isAir()
            &&(w.getBlockState(roof.below(4)).is(Blocks.ROOTED_DIRT)||w.getBlockState(roof.below(4)).is(Blocks.GRAVEL)
                ||w.getBlockState(roof.below(4)).is(Blocks.COARSE_DIRT)),
            "short grass beneath a supported lip does not shield soil");
        block(roof.east(2),Blocks.AIR);
        block(roof.below(4),Blocks.BEDROCK);
        check(scan.strip(w,roof.getX(),roof.getZ())==1&&w.getBlockState(roof).isAir()
            &&w.getBlockState(roof.below(4)).is(Blocks.BEDROCK),"broken span loses support and bedrock survives");
        var ridge=at.east(90).south(13);
        for(int i=0;i<=3;i++)block(ridge.east(i).below(i),Blocks.STONE_BRICK_STAIRS);
        block(ridge.east(3).below(4),Blocks.STONE_BRICKS);
        block(ridge.east(3).below(5),Blocks.DIRT);
        check(scan.strip(w,ridge.getX(),ridge.getZ())==0,"stair roof transfers load down to wall");
        block(ridge.east().below(),Blocks.AIR);
        check(!scan.braced(w,ridge,100),"missing stair interrupts roof support");
        var clay=at.east(93).south(7);
        block(clay,Blocks.TERRACOTTA);
        block(clay.below(),Blocks.DIRT);
        check(scan.strip(w,clay.getX(),clay.getZ())==0&&w.getBlockState(clay).is(Blocks.TERRACOTTA),
            "exposed terracotta masonry resists weak front");
        for(int j=1;j<=8;j++)block(clay.below(j),Blocks.TERRACOTTA);
        check(!Scour.terrain(w,clay,w.getBlockState(clay)),"tall terracotta wall is masonry");
        for(var q:BlockPos.betweenClosed(clay.offset(-1,0,-1),clay.offset(1,0,1)))block(q,Blocks.TERRACOTTA);
        check(Scour.terrain(w,clay,w.getBlockState(clay)),"terracotta deposit remains terrain");
        var beam=at.east(60).south(9);
        block(beam,Blocks.STONE_BRICKS);
        block(beam.east(),Blocks.STONE_BRICKS);
        block(beam.east().below(),Blocks.DIRT);
        check(!scan.braced(w,beam,100),"exposed beam breaks at medium strength");
        block(beam.east().above(4),Blocks.OAK_PLANKS);
        check(scan.braced(w,beam,100),"upper floor absorbs force before it reaches beam");
        var cabin=at.east(94).south(12);
        block(cabin,Blocks.OAK_LOG);
        block(cabin.east(),Blocks.OAK_PLANKS);
        block(cabin.below(),Blocks.DIRT);
        check(scan.strip(w,cabin.getX(),cabin.getZ())==0,"log cabin wall resists weak front");
        var giant=at.east(74).south(8);
        for(var q:BlockPos.betweenClosed(giant,giant.offset(1,4,1)))block(q,Blocks.DARK_OAK_LOG);
        for(var q:BlockPos.betweenClosed(giant.below(),giant.offset(1,-1,1)))block(q,Blocks.DIRT);
        check(Scour.vegetation(w,giant,w.getBlockState(giant))&&scan.grade(w,giant.west().below(),4)==4,
            "giant trunk is not a foundation");
        var branch=giant.above(3).west();
        w.setBlock(branch,Blocks.DARK_OAK_LOG.defaultBlockState().setValue(
            net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS,Direction.Axis.X),2);
        check(Scour.vegetation(w,branch,w.getBlockState(branch)),"sideways tree branch remains vegetation");
        var timbers=at.east(52).south(6);
        for(int i=0;i<3;i++)block(timbers.east(i),Blocks.OAK_LOG);
        check(!Scour.vegetation(w,timbers,w.getBlockState(timbers)),"straight log wall carries load");
        var rise=at.east(46).south(9);
        block(rise.above(),Blocks.DIRT);
        block(rise.above(2),Blocks.IRON_BLOCK);
        check(scan.grade(w,rise.offset(2,0,1),5)==1,"off-axis uphill footing");
        check(scan.grade(w,rise.offset(2,2,1),5)==3,"off-axis downhill footing");
        var base=at.east(32).south(8);
        for(int i=0;i<=5;i++)for(int j=0;j<8;j++)block(base.east(i).below(j),Blocks.DIRT);
        for(int i=1;i<=4;i++)block(base.above(i),Blocks.IRON_BLOCK);
        scan.strip(w,base.getX(),base.getZ());
        for(int i=1;i<=3;i++){
            var ground=base.east(i);
            scan.strip(w,ground.getX(),ground.getZ());
            check(w.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                ground.getX(),ground.getZ())-1==base.getY()-i+1,"foundation slope ring "+i);
        }
    }
    void testTerrainCover(){
        var at=new BlockPos(-2464,220,2048);
        var charge=Charge.compact(40);
        var soil=at.east(64);
        var tree=at.east(charge.devastation()+1);
        for(int x=0;x<=112;x+=16)w.getChunk((at.getX()+x)>>4,at.getZ()>>4);
        var ridge=BlockPos.betweenClosed(at.offset(20,-8,0),at.offset(43,36,7));
        for(int height:new int[]{0,7,36}){
            for(var q:ridge)block(q,q.getY()<=at.getY()+height?Blocks.STONE:Blocks.AIR);
            var scan=Scour.terrain(new Point(at),charge,w.getGameTime());
            for(int i=0;i<8;i++)block(soil.below(i),Blocks.DIRT);
            block(soil,Blocks.GRASS_BLOCK);
            block(tree,Blocks.GRASS_BLOCK);
            for(int i=1;i<=5;i++)block(tree.above(i),Blocks.OAK_LOG);
            block(tree.above(6),Blocks.OAK_LEAVES);
            int edits=scan.strip(w,soil.getX(),soil.getZ());
            int wind=scan.strip(w,tree.getX(),tree.getZ());
            boolean shield=height==36;
            check(edits>=0&&(edits==0)==shield&&w.getBlockState(soil).is(Blocks.GRASS_BLOCK)==shield,
                "same payload surface behind height "+height+" edits "+edits);
            check(wind>=0&&(wind==0)==shield&&w.getBlockState(tree.above(6)).is(Blocks.OAK_LEAVES)==shield,
                "same payload tree behind height "+height+" edits "+wind);
            if(shield){
                var high=Scour.terrain(new Point(at.above(60)),charge,w.getGameTime());
                check(high.cover(w,soil.getX(),soil.getY(),soil.getZ())==0,"high path clears mountain");
                for(var q:ridge)if(q.getY()>at.getY()+16)block(q,Blocks.AIR);
                var forest=Scour.terrain(new Point(at),charge,w.getGameTime());
                for(int n=1;n<24;n++)block(soil.above(n),Blocks.OAK_LOG);
                block(soil.above(24),Blocks.OAK_LEAVES);
                check(forest.cover(w,soil.getX(),soil.getY()+24,soil.getZ())==0
                    &&forest.strip(w,soil.getX(),soil.getZ())==0&&w.getBlockState(soil).is(Blocks.GRASS_BLOCK),
                    "tree canopy cannot raise the target ground above cover");
                block(soil.above(25),Blocks.SNOW);
                check(forest.ground(w,soil.above(25))==soil.getY(),"snow on leaves does not raise the target");
                block(soil.east(),Blocks.GRASS_BLOCK);
                check(forest.strip(w,soil.getX()+1,soil.getZ())==0&&w.getBlockState(soil.east()).is(Blocks.GRASS_BLOCK),
                    "adjacent column shares ridge protection");
                for(int n=1;n<=25;n++)block(soil.above(n),Blocks.AIR);
                var saved=gson.fromJson(gson.toJson(scan),Scour.class);
                for(var q:ridge)block(q,Blocks.AIR);
                int targetChunk=saved.order().indexOf(ChunkPos.containing(soil));
                saved.chunk=targetChunk;
                saved.column=columnIndex(soil);
                saved.born=w.getGameTime()-500;
                saved.step(w);
                check(saved.chunk>targetChunk||saved.column>columnIndex(soil),"sweep visited sheltered target");
                check(w.getBlockState(soil).is(Blocks.GRASS_BLOCK),
                    "original mountain profile survives excavation and restart");
            }
        }
        var missing=at.north(1024);
        var target=missing.east(96);
        block(target,Blocks.GRASS_BLOCK);
        var delayed=Scour.terrain(new Point(missing),charge,w.getGameTime());
        check(delayed.strip(w,target.getX(),target.getZ())<0&&w.getBlockState(target).is(Blocks.GRASS_BLOCK),
            "unloaded terrain defers the column");
        var gap=delayed.missing;
        var edge=new BlockPos(gap.getMinBlockX()-1,220,gap.getMinBlockZ()+8);
        check(delayed.braced(w,edge,100),"unknown support across chunk edge preserves roof");
        check(w.getChunkSource().getChunkNow(gap.x(),gap.z())==null,"cover never synchronously loads a missing chunk");
    }
    void testVegetation(){
        var charge=Charge.compact(200);
        var scan=Scour.terrain(impact,charge,w.getGameTime());
        check(scan.radius>charge.devastation()&&charge.fallout>scan.radius,"separate foliage and exposure limits");
        state.zones.clear();
        state.zones.add(new Zone(impact,w.getGameTime(),200,1,true));
        var restored=gson.fromJson(gson.toJson(scan),Scour.class);
        check(restored.scorch==charge.devastation()&&restored.radius==scan.radius,"vegetation band survives restart");
        check(restored.completedRadius()==0,"no terrain released before edits");
        int previous=0;
        boolean safe=true;
        for(var chunk:restored.order()){
            int bound=restored.completedRadius();
            safe&=bound>=previous&&bound<=Math.max(0,restored.distance(chunk)-12);
            previous=bound;
            restored.chunk++;
        }
        check(safe&&restored.completedRadius()==restored.radius,"safe increasing terrain release radius");
        restored.chunk=0;
        for(int cx=2;cx<=29;cx++)for(int cz=0;cz<=2;cz++)w.getChunk(cx,cz);
        var edgeTree=impact.pos().east(restored.scorch);
        block(edgeTree,Blocks.GRASS_BLOCK);
        block(edgeTree.above(),Blocks.FERN);
        block(edgeTree.above(18),Blocks.OAK_LEAVES);
        check(restored.ground(w,edgeTree.above(18))==edgeTree.getY(),"measure through foliage and ferns");
        check(restored.strip(w,edgeTree.getX(),edgeTree.getZ())>0
            &&w.getBlockState(edgeTree.above(18)).isAir()&&w.getBlockState(edgeTree.above()).isAir()
            &&!w.getBlockState(edgeTree).is(Blocks.DIRT)&&!w.getBlockState(edgeTree).is(Blocks.GRASS_BLOCK),
            "exposed ground at scorch boundary burns even when foliage extends outside");
        int nearLoss=0,lost=0;
        boolean resolved=true;
        for(int cx=30;cx<=31;cx++)for(int cz=0;cz<=2;cz++)w.getChunk(cx,cz);
        // Compare equal strips in the inner and outer parts of the vegetation band.
        for(int distance:new int[]{424,460})for(int dx=-8;dx<8;dx++)for(int z=0;z<48;z++){
            var patch=impact.pos().offset(distance+dx,0,z);
            w.getChunk(patch.getX()>>4,z>>4);
            block(patch,Blocks.GRASS_BLOCK);
            resolved&=restored.strip(w,patch.getX(),z)>=0;
            resolved&=w.getBlockState(patch).is(Blocks.DIRT)||w.getBlockState(patch).is(Blocks.GRASS_BLOCK);
            if(w.getBlockState(patch).is(Blocks.DIRT)){
                if(distance==424)nearLoss++;else lost++;
            }
        }
        check(resolved,"all grass samples resolved to dirt or grass");
        check(nearLoss<16*48,"some grass survives in the inner wind band");
        check(nearLoss>lost,"grass loss falls with distance");
        check(lost>0&&lost<16*48,"partial loss of grass in outer band");
        var beyond=impact.pos().east(scan.radius+1);
        w.getChunk(beyond.getX()>>4,0);
        block(beyond,Blocks.GRASS_BLOCK);
        check(restored.strip(w,beyond.getX(),0)==0&&w.getBlockState(beyond).is(Blocks.GRASS_BLOCK)&&
            irradiated(w,beyond),"radiation beyond vegetation damage");
        check(!irradiated(w,impact.pos().east(charge.fallout+1)),"growth outside field");
        for(int mode=0;mode<3;mode++){
            int x=416,z=mode*24;
            while((Scour.speckle(x,z)>>4)%3!=mode)z++;
            var q=new BlockPos(x,230,z);
            w.getChunk(x>>4,z>>4);
            for(int i=0;i<8;i++)block(q.east(i),Blocks.GRASS_BLOCK);
            for(int i=1;i<=6;i++)block(q.above(i),Blocks.OAK_LOG);
            block(q.above(7),Blocks.OAK_LEAVES);
            WindDamage.apply(w,q.above(7),impact,1);
            check(w.getBlockState(q.above(7)).isAir(),"lost leaves "+mode);
            check(switch(mode){
                case 0->w.getBlockState(q.above()).isAir();
                case 1->w.getBlockState(q.above(3)).is(Blocks.OAK_LOG)&&w.getBlockState(q.above(4)).isAir();
                default->w.getBlockState(q.above().east(3)).is(Blocks.OAK_LOG);
            },"tree damage "+mode);
            int logs=dropped(q,Items.OAK_LOG);
            for(int i=1;i<=6;i++){
                if(w.getBlockState(q.above(i)).is(Blocks.OAK_LOG))logs++;
                if(w.getBlockState(q.above().east(i)).is(Blocks.OAK_LOG))logs++;
            }
            check(logs==6,"standing, fallen and dropped logs balance "+mode);
        }
        var ground=impact.pos().east(390);
        w.getChunk(ground.getX()>>4,0);
        block(ground,Blocks.GRASS_BLOCK);
        block(ground.above(),Blocks.SHORT_GRASS);
        WindDamage.apply(w,ground.above(),impact,1);
        check(w.getBlockState(ground).is(Blocks.DIRT)&&w.getBlockState(ground.above()).isAir(),"bare soil outside scorch");
        block(ground,Blocks.GRASS_BLOCK);
        block(ground.above(),Blocks.SNOW);
        WindDamage.apply(w,ground.above(),impact,1);
        check(w.getBlockState(ground).is(Blocks.DIRT),"snow does not shelter grass");
        block(ground.west(),Blocks.GRASS_BLOCK);
        var grass=w.getBlockState(ground.west());
        for(int i=0;i<300;i++)grass.randomTick(w,ground.west(),w.getRandom());
        check(w.getBlockState(ground).is(Blocks.DIRT)&&irradiated(w,ground),"grass cannot spread into hot soil");
        var farm=ground.south(4);
        block(farm,Blocks.FARMLAND);
        block(farm.above(),Blocks.WHEAT);
        var wheat=w.getBlockState(farm.above());
        for(int i=0;i<100;i++)wheat.randomTick(w,farm.above(),w.getRandom());
        check(w.getBlockState(farm.above()).equals(wheat),"wheat stays dormant");
        var meal=new ItemStack(Items.BONE_MEAL,8);
        check(!BoneMealItem.growCrop(meal,w,ground.west())&&meal.getCount()==8,"no forced growth");
        block(ground.above(),Blocks.OAK_SAPLING);
        var sapling=w.getBlockState(ground.above());
        for(int i=0;i<200;i++)sapling.randomTick(w,ground.above(),w.getRandom());
        check(w.getBlockState(ground.above()).is(Blocks.OAK_SAPLING),"sapling stays dormant");
        block(ground.above(),Blocks.AIR);
        state.zones.clear();
        state.zones.add(new Zone(impact,w.getGameTime()-20*charge.halfLife(),200));
        for(int i=0;i<300;i++)grass.randomTick(w,ground.west(),w.getRandom());
        check(w.getBlockState(ground).is(Blocks.GRASS_BLOCK),"grass returns after decay");

        // A nearby observer should see the change on arrival, with no second
        // excavation when the slower, persistent sweep catches up.
        var watch=impact.pos().east(360);
        w.getChunk(watch.getX()>>4,0);
        move(watch.above(3));
        block(watch,Blocks.STONE);
        block(watch.above(),Blocks.OAK_LOG);
        scan.nearby(w,358,Long.MAX_VALUE);
        check(w.getBlockState(watch.above()).is(Blocks.OAK_LOG),"local front waits");
        scan.nearby(w,362,Long.MAX_VALUE);
        check(w.getBlockState(watch.above()).isAir(),"local tree breaks on arrival");
        var saved=gson.fromJson(gson.toJson(scan),Scour.class);
        check(saved.local.equals(scan.local),"local column mask persists");
        block(watch.above(),Blocks.OAK_LOG);
        saved.chunk=saved.order().indexOf(ChunkPos.containing(watch));
        saved.column=columnIndex(watch);
        saved.born=w.getGameTime()-500;
        saved.step(w);
        check(w.getBlockState(watch.above()).is(Blocks.OAK_LOG),"main sweep skips local edits");
        var mountain=BlockPos.betweenClosed(240,228,0,263,262,5);
        for(var q:mountain)block(q,Blocks.STONE);
        var behind=Scour.terrain(impact,charge,w.getGameTime());
        behind.nearby(w,362,Long.MAX_VALUE);
        int index=behind.order().indexOf(ChunkPos.containing(watch));
        check(behind.local.get(index).get(columnIndex(watch))&&w.getBlockState(watch.above()).is(Blocks.OAK_LOG),
            "nearby sweep leaves sheltered tree intact");
        move(home);
    }
    // Exercise the vanilla movement handler without a network client's teleport acknowledgements.
    void walk(Vec3 to){
        try{
            var method=ServerGamePacketListenerImpl.class.getDeclaredMethod("handlePlayerPositionChange",
                double.class,double.class,double.class,float.class,float.class,boolean.class,boolean.class);
            method.setAccessible(true);
            p.connection.resetPosition();
            method.invoke(p.connection,to.x,to.y,to.z,p.getYRot(),p.getXRot(),true,false);
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    void testRecovery(){
        check(Math.abs(Sickness.recover(15)-14.65)<1e-9,"mild recovery at 35 mSv per second");
        check(Sickness.recover(.2)==0,"mild recovery clears residual dose");
        check(Math.abs(Sickness.recover(16)-15.98)<1e-9,"moderate recovery starts at 1.6 Sv");
        double dose=30;
        for(int i=0;i<600;i++)dose=Sickness.recover(dose);
        check(Math.abs(dose-18)<1e-8,"3 Sv still moderate after ten minutes");
        for(int i=0;i<160;i++)dose=Sickness.recover(dose);
        check(dose==0,"recovery accelerates below 1.6 Sv");
        check(Math.abs(Sickness.recover(34.99)-34.97)<1e-9,"moderate recovery just below severe");
        for(double d:new double[]{35,65,65.01,120})check(Sickness.recover(d)==d,"no natural recovery at "+d);
        state.dose.put(pilot,35.);
        p.setHealth(10);
        Sickness.update(p,0,20);
        check(!p.canHealNaturally(),"no food spent on blocked health regeneration");
        var food=new net.minecraft.world.food.FoodData();
        food.setFoodLevel(20);
        food.setSaturation(6);
        for(int i=0;i<100;i++)food.tick(p);
        check(p.getHealth()==10&&food.getFoodLevel()==20&&food.getSaturationLevel()==6,
            "food ticks cannot heal or spend saturation during severe sickness");
        p.healNaturally(6);
        p.heal(6);
        check(state.dose.get(pilot)==35&&p.getHealth()==10,"severe sickness blocks recovery and healing outside");
        Sickness.update(p,.5,40);
        check(state.dose.get(pilot)==35.5,"new exposure still adds dose");
        make("antirad").finishUsingItem(w,p);
        check(p.canHealNaturally(),"natural healing enabled after treatment");
        p.healNaturally(3);
        p.heal(3);
        check(p.getHealth()==16&&state.dose.get(pilot)==5.5,"medicine restores healing below severe threshold");
        for(int i=0;i<100;i++)food.tick(p);
        check(p.getHealth()>16&&food.getSaturationLevel()<6,"food regeneration resumes and spends saturation after treatment");
        Sickness.update(p,0,80);
        check(Math.abs(state.dose.get(pilot)-5.15)<1e-8,"natural recovery resumes after medicine");
        for(int t=0;t<100;t++)p.getCooldowns().tick();
        p.removeAllEffects();
        state.dose.remove(pilot);
        p.setHealth(p.getMaxHealth());
    }
    void testMedicine(){
        p.getInventory().clearContent();
        check(run(p,"craft antirad")==0,"medicine requires ingredients");
        for(int i=0;i<4;i++){
            supply("antirad");
            check(run(p,"craft antirad")==1,"craft medicine");
        }
        var bottle=p.getInventory().getItem(p.getInventory().getSelectedSlot());
        check(id(bottle).equals("antirad")&&bottle.getCount()==4,"stack of four doses");
        check(bottle.getMaxStackSize()==16,"medicine stacks to sixteen");
        var hp=p.getMaxHealth();
        for(double d:new double[]{7.9,8,16,24,35,65,65.1}){
            Sickness.sync(p,d);
            check(p.getMaxHealth()==hp-(d>65?8:d>=35?4:0),"health cap at "+d);
        }
        Sickness.sync(p,0);
        check(p.getMaxHealth()==hp,"sickness cap removed");
        p.setHealth(hp);
        state.dose.put(pilot,120.);
        Sickness.sync(p,120);
        check(Sickness.reading(p).equals("Dose 12.000 Sv"),"legacy maximum dose in sieverts");
        new ItemStack(Items.HONEY_BOTTLE).finishUsingItem(w,p);
        check(state.dose.get(pilot)==120,"ordinary honey cannot treat exposure");
        var cooldowns=p.getCooldowns();
        var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
        p.gameMode.useItem(p,w,bottle,hand);
        check(p.isUsingItem(),"start drinking at full hunger");
        p.releaseUsingItem();
        check(bottle.getCount()==4&&state.dose.get(pilot)==120&&!cooldowns.isOnCooldown(bottle),"interrupted drink has no effect");
        for(int i=1;i<=4;i++){
            check(!cooldowns.isOnCooldown(bottle),"medicine ready");
            var result=bottle.finishUsingItem(w,p);
            if(i==4)check(result.is(Items.GLASS_BOTTLE),"last drink returns bottle");
            else{
                p.gameMode.useItem(p,w,bottle,hand);
                check(!p.isUsingItem(),"early second drink refused");
            }
            check(p.getMaxHealth()==hp-(i==1?8:i==2?4:0),"health cap after dose "+i);
            check(p.getHealth()==hp-8,"treatment never damages or heals current hearts "+i);
            if(i<=2){
                Sickness.update(p,0,60);
                p.heal(2);
                check(p.getHealth()==hp-8&&severeSickness(p),"partial course still blocks healing "+i);
            }
            if(i==1)check(Sickness.reading(p).equals("Dose 9.000 Sv"),"medicine reduces displayed dose by 3 Sv");
            check(bottle.getCount()==4-i,"one drink consumed");
            check(state.dose.getOrDefault(pilot,0.)==120-30*i,"severe exposure after dose "+i);
            for(int t=0;t<99;t++)cooldowns.tick();
            check(cooldowns.isOnCooldown(make("antirad"))&&!cooldowns.isOnCooldown(make("counter")),"shared medicine-only cooldown");
            cooldowns.tick();
        }
        p.removeAllEffects();
        p.setHealth(hp);
        check(!state.dose.containsKey(pilot),"four doses clear maximum exposure");
        check(p.getInventory().countItem(Items.GLASS_BOTTLE)==3,"stacked drinks return bottles");
        make("antirad").finishUsingItem(w,p);
        check(!state.dose.containsKey(pilot),"healthy player cannot bank protection");
        for(int t=0;t<100;t++)cooldowns.tick();
        state.dose.put(pilot,4.);
        make("antirad").finishUsingItem(w,p);
        check(!state.dose.containsKey(pilot),"no negative exposure or stored protection");
        p.getInventory().clearContent();
    }
    Zone pulse;
    void testCircuit(){
        var pc=home.offset(-10,25,6);
        var pad=pc.east(20);
        if(tick==10){
            for(var q:BlockPos.betweenClosed(pad.offset(-1,0,-1),pad.offset(1,0,1)))
                block(q,q.equals(pad)?Blocks.LODESTONE:Blocks.POLISHED_BLACKSTONE);
            state.pads.add(pad.asLong());
            state.computers.add(pc.asLong());
            block(pc,Blocks.REDSTONE_BLOCK);
            for(int i=1;i<=18;i++){
                block(pc.east(i).below(),Blocks.STONE);
                block(pc.east(i),Blocks.REDSTONE_WIRE);
            }
            check(PadLink.find(w,pc)==null,"dust limit");
            w.setBlockAndUpdate(pc.east(16),Blocks.REPEATER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.RepeaterBlock.FACING,Direction.WEST));
        }
        if(tick==25){
            check(pad.equals(PadLink.find(w,pc)),"repeater restores signal after 15 dust");
            block(pc.east(4),Blocks.AIR);
            check(PadLink.find(w,pc)==null,"cut cable");
            block(pc.east(4),Blocks.REDSTONE_WIRE);
            w.setBlockAndUpdate(pc.east(16),Blocks.REPEATER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.RepeaterBlock.FACING,Direction.EAST));
            check(PadLink.find(w,pc)==null,"reversed repeater");
            for(var q:BlockPos.betweenClosed(pc.offset(0,-1,-1),pad.offset(1,0,1)))block(q,Blocks.AIR);
        }
    }
    void testTorch(){
        testCircuit();
        var pos=home.offset(5,20,5);
        if(tick==10){
            block(pos.below(),Blocks.STONE);
            block(pos,Blocks.REDSTONE_TORCH);
            block(pos.above(),Blocks.REDSTONE_LAMP);
            check(Pulse.torch(w.getBlockState(pos)),"torch lit before outage");
            var sky=new Point(pos.above(224));
            // Force an already pending vanilla tick and the last 30 ticks of an outage.
            pulse=new Zone(sky,w.getGameTime()-130,64,1,false,true,null,new Airburst(224));
            state.zones.add(pulse);
            w.scheduleTick(pos,Blocks.REDSTONE_TORCH,2);
            Pulse.start(w,sky);
        }
        if(tick==25||tick==55){
            check(Pulse.torch(w.getBlockState(pos))==(tick==55),"torch pulse "+tick);
            check(w.getBlockState(pos.above()).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)==(tick==55),"lamp pulse "+tick);
        }
        if(tick==55){
            state.zones.remove(pulse);
            block(pos.above(),Blocks.AIR);
            block(pos,Blocks.AIR);
            block(pos.below(),Blocks.AIR);
        }
    }
    void testAirburst(){
        var c=Charge.atLaunch(64,true);
        check(run(p,"heights 64")==1&&run(p,"heights 0")==0,"preset lookup");
        var at=new Point(p.blockPosition());
        int floor=Airburst.surface(w,at);
        for(long kg:new long[]{1,3,64,144,Long.MAX_VALUE}){
            var load=Charge.atLaunch(kg,true);
            int mode=0;
            for(String preset:List.of("low","high","extreme")){
                var burst=new Airburst(Airburst.offset(preset,load));
                check(burst.mode(load)==++mode&&burst.cue(load)/512==mode-1,"air preset and visual cue "+kg+" "+preset);
            }
            check(Airburst.offset("agl:73",load)==73,"fixed altitude independent of payload");
        }
        check(Airburst.offset("low",c)==16&&Airburst.offset("high",c)==96&&Airburst.offset("extreme",c)==224,"64 kg preset heights");
        var mixed=new Flight(at,List.of(at,at,at),0,300,List.of(3L,64L,64L),true,List.of(-1,0,73));
        var resolved=Airburst.resolve(w,gson.fromJson(gson.toJson(mixed),Flight.class));
        check(resolved.targets().get(0).equals(at)&&resolved.targets().get(1).y()==floor&&resolved.targets().get(2).y()==floor+73,"mixed saved MIRV heights");
        var high=new Airburst(96);
        var extreme=new Airburst(224);
        check(high.scar(c)<c.devastation()&&high.ash(c)<c.ashReach()&&high.fallout(c)<c.fallout,"reduced high footprint");
        check(extreme.scar(c)==0&&extreme.ash(c)==0&&extreme.fallout(c)==0&&extreme.wave(c)<extreme.height(),"no extreme ground sweep");
        var saved=state.zones;
        try{
            state.zones=new Fallout();
            var sky=new Point(at.x(),floor+224,at.z());
            var z=new Zone(sky,500,64,1,false,true,null,extreme);
            state.zones.add(gson.fromJson(gson.toJson(z),Zone.class));
            check(Pulse.jammed(p,500)&&Pulse.jammed(p,659)&&!Pulse.jammed(p,660),"electronics restored after pulse");
            check(Effects.ashCount(p.position(),1100)==0&&Effects.field(p.position(),501)==0,"no extreme ground contamination");
        }finally{state.zones=saved;}
    }
    void testBurial(){
        var saved=state.zones;
        var c=new BlockPos(8,255,8);
        var pt=new Point(c);
        var charge=Charge.of(64);
        var now=w.getGameTime();
        try{
            check(Burial.detect(w,pt,charge)==null,"regular surface effect unchanged");
            for(var q:BlockPos.betweenClosed(c.offset(-3,-3,-3),c.offset(3,39,3))){
                if(Math.abs(q.getX()-8)>1||Math.abs(q.getZ()-8)>1||q.getY()<254||q.getY()>256)
                    w.setBlock(q,Blocks.STONE.defaultBlockState(),2);
            }
            var closed=Burial.detect(w,pt,charge);
            check(closed.mode()==Burial.SEALED,"intact gallery contains blast");
            state.zones=new Fallout();
            var z=new Zone(pt,now,64,1,false,true,closed);
            state.zones.add(z);
            check(z.ashRange(charge)==0&&Effects.ashCount(pt.center(),now+1200)==0
                &&state.zones.weather(now+1200).isEmpty(),"no surface plume from sealed chamber");
            check(Shelter.reading(w,pt.center(),now)==1&&Effects.field(pt.center().add(0,40,0),now)==0,
                "sealed chamber holds radiation at source");
            var job=new Blast(pt,64);
            job.burial=closed;
            job.cursor=121;
            var copy=gson.fromJson(gson.toJson(job),Blast.class);
            check(copy.burial.equals(closed)&&copy.cursor==121,"underground excavation resumes on load");
            check(gson.fromJson(gson.toJson(z),Zone.class).equals(z),"underground field survives save");
            for(int x=1;x<=3;x++)block(c.east(x),Blocks.AIR);
            var vent=Burial.detect(w,pt,charge);
            check(vent.mode()==Burial.VENT&&vent.outlet().x()>pt.x(),"gallery vents through side exit");
            state.zones.clear();
            z=new Zone(pt,now,64,1,false,true,vent);
            state.zones.add(z);
            check(z.radius()<charge.fallout&&z.ashRange(charge)<charge.ashReach()
                &&Effects.ashCount(z.plume().center(),now+1200)>0,"vented field and ash localized");
            for(int h=8;h<=39;h++)block(c.above(h),Blocks.AIR);
            var plug=Burial.detect(w,pt,charge);
            check(plug.mode()==Burial.VENT&&plug.outlet().y()==295,"thin shaft plug vents at rim");
            for(var q:BlockPos.betweenClosed(c.offset(-3,8,-3),c.offset(3,39,3)))block(q,Blocks.AIR);
            block(c.above(8),Blocks.OAK_LOG);
            check(Burial.surface(w,8,8)==263,"log above shaft excluded from cover");
            block(c.above(8),Blocks.AIR);
            var open=Burial.detect(w,pt,charge);
            check(open.mode()==Burial.BREAK&&open.scar(charge)==charge.devastation(),"shallow cover breaks through");
            job.cursor=0;
            job.burial=open;
            job.ejected=64;
            open.step(w,job);
            check(job.cursor>0&&w.getBlockState(c.above(4)).isAir()&&job.ejected==64,"breakthrough excavates and respects debris cap");
        }finally{
            state.zones=saved;
            for(var q:BlockPos.betweenClosed(c.offset(-3,-3,-3),c.offset(3,39,3)))w.setBlock(q,Blocks.AIR.defaultBlockState(),2);
            Shelter.clear();
        }
    }
    void testShelter(){
        var saved=state.zones;
        var old=p.position();
        state.zones=new Fallout();
        var c=new BlockPos(8,260,8);
        var eye=Vec3.atCenterOf(c);
        var now=w.getGameTime();
        var first=c.offset(-4,-2,-4);
        var last=c.offset(4,5,4);
        var hatch=c.above(4);
        var wall=c.east(3).above();
        var crop=c.west();
        var water=c.north();
        var pen=c.south().above();
        var animal=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        animal.snapTo(Vec3.atCenterOf(pen),0,0);
        animal.tickCount=Math.floorMod(-animal.getId(),20);
        var hp=animal.getHealth();
        try{
            state.zones.add(new Zone(new Point(c),now,3));
            check(Shelter.reading(w,eye,now)==1,"uncovered field unchanged");
            for(var q:BlockPos.betweenClosed(first,last)){
                if(Math.abs(q.getX()-8)>2||Math.abs(q.getZ()-8)>2||q.getY()<260||q.getY()>263)
                    w.setBlock(q,Blocks.STONE.defaultBlockState(),2);
            }
            block(crop,Blocks.FARMLAND);
            block(crop.above(),Blocks.WHEAT);
            block(water,Blocks.WATER);
            block(pen.below(),Blocks.GRASS_BLOCK);
            block(c.above(3),Blocks.TORCH);
            check(Shelter.reading(w,eye,now)==0,"double stone seals shelter");
            check(!RadiationBoundary.deny(p,w,eye,true),"unsuited player can enter clean shelter");
            p.snapTo(eye,0,0);
            check(RadiationBoundary.deny(p,w,eye.add(6,0,0),false),"suit needed to leave shelter into fallout");
            check(!irradiated(w,pen.below())&&!irradiated(w,crop.above()),"protected pasture and crops");
            check(BoneMealItem.growCrop(new ItemStack(Items.BONE_MEAL),w,crop.above()),"indoor wheat accepts fertilizer");
            check(!Wildlife.blocked(EntityTypes.COW,w,EntitySpawnReason.NATURAL,pen),"passive spawn shielded");
            animal.baseTick();
            check(animal.getHealth()==hp,"livestock safe indoors");
            var beef=animal.spawnAtLocation(w,new ItemStack(Items.BEEF));
            check(beef!=null&&beef.getItem().is(Items.BEEF),"sheltered food stays edible");
            beef.discard();
            Effects.exposure(w,now+20-now%20);
            check(!state.dose.containsKey(pilot),"sheltered player takes no dose");
            check(Shelter.reading(w,Vec3.atCenterOf(water),now)==0,"clean indoor water");
            block(wall,Blocks.AIR);
            double thin=Shelter.reading(w,eye,now);
            check(thin>Effects.TRACE&&thin<1,"one stone layer attenuates");
            block(wall.east(),Blocks.GLASS);
            check(Shelter.reading(w,eye,now)>thin,"glass admits more fallout than stone");
            block(wall.east(),Blocks.IRON_BLOCK);
            check(!irradiated(w,c),"one iron layer seals");
            block(wall.east(),Blocks.AIR);
            check(irradiated(w,c)&&irradiated(w,water),"breach exposes room and water");
            block(wall,Blocks.STONE);
            block(wall.east(),Blocks.STONE);
            check(!irradiated(w,c),"repair restores seal immediately");
            var door=Blocks.IRON_DOOR.defaultBlockState();
            var top=net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER;
            var upper=net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;
            var open=net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;
            w.setBlock(wall.below(),door,2);
            w.setBlock(wall,door.setValue(upper,top),2);
            block(wall.east(),Blocks.AIR);
            block(wall.east().below(),Blocks.AIR);
            check(!irradiated(w,c),"closed iron door seals exit");
            w.setBlock(wall.below(),door.setValue(open,true),2);
            w.setBlock(wall,door.setValue(upper,top).setValue(open,true),2);
            double shallow=Shelter.reading(w,eye,now);
            check(shallow>Effects.TRACE&&shallow<1,"open iron door leaks");
            block(hatch.above(2),Blocks.STONE);
            check(Shelter.reading(w,eye,now)<shallow,"extra underground cover reduces leakage");
            block(hatch.above(2),Blocks.AIR);
            w.setBlock(wall.below(),door,2);
            w.setBlock(wall,door.setValue(upper,top),2);
            check(!irradiated(w,c),"closing door restores protection");
            // Split the room with a weak internal wall and close a wooden door.
            for(int z=-2;z<=2;z++)for(int y=0;y<4;y++)block(c.offset(1,y,z),Blocks.OAK_PLANKS);
            var inner=Blocks.OAK_DOOR.defaultBlockState();
            w.setBlock(c.east(),inner,2);
            w.setBlock(c.east().above(),inner.setValue(upper,top),2);
            check(!irradiated(w,c)&&!irradiated(w,c.east(2)),"internal partition does not leak");
            w.setBlock(wall.below(),door.setValue(open,true),2);
            w.setBlock(wall,door.setValue(upper,top).setValue(open,true),2);
            check(irradiated(w,c)&&irradiated(w,c.east(2)),"weak inner door admits fallout from open airlock");
            for(int z=-2;z<=2;z++)for(int y=0;y<4;y++)block(c.offset(1,y,z),Blocks.IRON_BLOCK);
            w.setBlock(c.east(),door,2);
            w.setBlock(c.east().above(),door.setValue(upper,top),2);
            check(!irradiated(w,c)&&irradiated(w,c.east(2)),"iron airlock protects occupied room");
            w.setBlock(wall.below(),door,2);
            w.setBlock(wall,door.setValue(upper,top),2);
            check(!irradiated(w,c.east(2)),"closed airlock clears");
            block(hatch.above(),Blocks.AIR);
            var lid=Blocks.IRON_TRAPDOOR.defaultBlockState();
            w.setBlock(hatch,lid,2);
            check(!irradiated(w,c),"closed iron hatch");
            w.setBlock(hatch,lid.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN,true),2);
            check(irradiated(w,c)&&irradiated(w,crop.above()),"open vent exposes crops");
            check(!BoneMealItem.growCrop(new ItemStack(Items.BONE_MEAL),w,crop.above()),"unsealed wheat rejects fertilizer");
            animal.baseTick();
            check(animal.getHealth()<hp,"open hatch exposes livestock");
            w.setBlock(hatch,lid,2);
            state.zones.add(new Zone(new Point(c.east()),now,3));
            check(!irradiated(w,c)&&!irradiated(w,water),"hatch seals against overlapping zones");
            block(hatch,Blocks.AIR);
            check(Shelter.reading(w,eye,now)==1,"vertical shaft admits full field");
            check(!w.getChunkSource().hasChunk(8000,8000)
                &&Shelter.transmission(w,new BlockPos(128000,60,128000))==1
                &&!w.getChunkSource().hasChunk(8000,8000),"checks never load distant chunks");
        }finally{
            state.zones=saved;
            p.snapTo(old,0,0);
            for(var q:BlockPos.betweenClosed(first,last))w.setBlock(q,Blocks.AIR.defaultBlockState(),2);
            Shelter.clear();
            RadiationBoundary.clear();
        }
    }
    void testBoundary(){
        long now=w.getGameTime();
        int radius=Charge.of(3).fallout;
        check(Sickness.rate(0).equals("0 µSv/h"),"clean field reading");
        check(Sickness.rate(1).equals("360.000 Sv/h"),"peak unshielded rate");
        check(Sickness.rate(.5).equals("180.000 Sv/h"),"half strength rate");
        check(Sickness.rate(1./360000).equals("1.00 mSv/h"),"millisievert rate");
        check(Sickness.rate(1./360000000).equals("1.00 µSv/h"),"microsievert rate");
        check(Sickness.rate(.999999/360000).equals("1.00 mSv/h"),"round up to millisieverts");
        check(Sickness.rate(999.999/360000).equals("1.000 Sv/h"),"round up to sieverts");
        check(Sickness.rate(1e-14).equals("<0.01 µSv/h"),"positive field below precision");
        state.dose.put(pilot,Effects.uptake(.5,0,false));
        check(Sickness.reading(p).equals("Dose 50.00 mSv"),"one second at 180 Sv/h");
        state.dose.put(pilot,Effects.uptake(.5,4,false));
        check(Sickness.reading(p).equals("Dose 10.00 mSv"),"suit reduces personal reading");
        state.dose.remove(pilot);
        var safe=p.position();
        for(var hand:List.of(EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND)){
            var held=p.getItemBySlot(hand);
            p.setItemSlot(hand,make("counter"));
            check(Effects.holdingCounter(p),"counter active in "+hand);
            check(has(p,"counter")&&Sickness.reading(p).equals("Dose 0 µSv"),"shared counter and dose meter in "+hand);
            p.setItemSlot(hand,held);
        }
        check(!Effects.holdingCounter(p),"no automatic radiation readings");
        var edge=safe.add(1,0,0);
        var inside=edge.add(.5,0,0);
        var source=new Point(home.east(radius+1));
        var field=new Zone(source,now);
        state.zones.add(field);
        walk(edge);
        check(p.position().equals(edge),"can walk to radiation boundary");
        RadiationBoundary.check(p,now);
        walk(inside);
        check(p.position().equals(edge),"unsuited walking blocked");
        p.snapTo(inside,0,0);
        RadiationBoundary.check(p,now);
        check(p.position().equals(edge),"server-driven movement corrected");
        var cart=EntityTypes.MINECART.create(w,EntitySpawnReason.COMMAND);
        cart.snapTo(edge,0,0);
        w.addFreshEntity(cart);
        check(p.startRiding(cart),"mounted minecart at boundary");
        cart.snapTo(inside.add(1,0,0),0,0);
        cart.positionRider(p);
        check(Effects.field(p.position(),now)>0,"minecart carried passenger inside");
        RadiationBoundary.check(p,now);
        check(!p.isPassenger()&&p.position().equals(edge),"unsuited rider returned to safe position");
        cart.discard();
        // Carpet's fake player returns itself even on cancellation. Check the actual destination.
        p.teleportTo(w,inside.x,inside.y,inside.z,Set.of(),0,0,true);
        check(p.position().equals(edge),"unsuited teleport rejected");
        p.teleportTo(inside.x,inside.y,inside.z);
        p.teleportRelative(.5,0,0);
        check(p.position().equals(edge),"absolute and relative teleports blocked");
        p.teleportTo(w,.5,0,0,Set.of(Relative.X,Relative.Y,Relative.Z),0,0,true);
        check(p.position().equals(edge),"relative transition blocked");
        for(String name:List.of("hood","coat","pants","boots")){
            var item=make(name);
            p.setItemSlot(p.getEquipmentSlotForItem(item),item);
            if(!name.equals("boots")){
                walk(inside);
                check(p.position().equals(edge),"partial suit blocked after "+name);
            }
        }
        walk(inside);
        check(p.position().equals(inside),"complete suit allows walking");
        p.teleportTo(w,inside.x+1,inside.y,inside.z,Set.of(),0,0,true);
        check(p.position().equals(inside.add(1,0,0)),"complete suit allows teleport");
        long sample=now+20-now%20;
        Effects.exposure(w,sample);
        check(Math.abs(state.dose.get(pilot)-.2*Effects.field(p.position(),sample))<1e-8,"full suit retains 20 percent dose");
        p.setItemSlot(EquipmentSlot.FEET,ItemStack.EMPTY);
        p.teleportRelative(0,1,0);
        check(p.position().equals(inside.add(1,0,0)),"broken suit blocks equal-dose teleport");
        p.teleportRelative(1,0,0);
        check(p.position().equals(inside.add(1,0,0)),"broken suit blocks teleport deeper");
        p.teleportRelative(-.25,0,0);
        check(p.position().equals(inside.add(.75,0,0)),"broken suit permits teleport toward safety");
        state.zones.add(new Zone(new Point(home.east(radius+2)),now));
        walk(inside);
        RadiationBoundary.check(p,now);
        check(p.position().equals(inside),"broken boots allow escape through overlapping fields");
        walk(edge);
        check(p.position().equals(edge),"can walk out with damaged suit");
        walk(inside);
        check(p.position().equals(edge),"damaged suit cannot reenter");
        state.zones.clear();
        state.zones.add(new Zone(new Point(home),now));
        RadiationBoundary.check(p,now);
        walk(safe);
        check(p.position().equals(safe),"blast around player permits movement inside");
        var separate=home.east(radius*3);
        state.zones.add(new Zone(new Point(separate),now));
        var landing=separate.east(radius-2);
        move(landing);
        check(p.position().equals(safe),"weaker disconnected destination blocked");
        state.zones.add(new Zone(new Point(home.east(radius*3/2)),now));
        move(landing);
        check(p.blockPosition().equals(landing),"weaker overlapping escape destination allowed");
        p.teleportTo(landing.getX()+.5,landing.getY(),landing.getZ()+.5);
        p.teleportTo(landing.getX()+1.5,landing.getY(),landing.getZ()+.5);
        check(p.blockPosition().equals(landing.east()),"absolute teleport to weaker field");
        move(home.west(radius+2));
        check(Effects.field(p.position(),now)==0,"unsuited teleport out");
        p.setGameMode(GameType.CREATIVE);
        move(home);
        check(p.blockPosition().equals(home),"creative bypass");
        p.setGameMode(GameType.SURVIVAL);
        state.zones.clear();
        state.zones.add(new Zone(source,now-20*Charge.of(3).halfLife()));
        state.zones.add(new Zone(source,now));
        move(home.east(2));
        check(p.blockPosition().equals(home),"remaining active zone blocks entry");
        state.zones.removeLast();
        move(home.east(2));
        check(p.blockPosition().equals(home.east(2)),"decayed field permits entry");
        state.zones.clear();
        state.dose.remove(pilot);
        p.getInventory().clearContent();
        move(home);
        RadiationBoundary.check(p,now);
    }
    void setup(MinecraftServer s){
        w=s.overworld();
        restart=System.getenv("ASH_PHASE").equals("restart");
        if(restart){
            check(state.silentSites.contains(Sites.vault(w.getSeed(),18,0).asLong()),"unscanned damage persisted before unload");
            verifySignals("restart");
            returnRemote(s);
            check(state.waves.stream().anyMatch(a->a.livingRadius==494&&a.hit.contains(pilot)&&a.active(w.getGameTime())),"active wave and player hit restored");
            check(state.flights.size()==2&&state.flights.getFirst().targets().size()==3,"pending MIRV restored");
            check(state.flights.getFirst().charges().equals(List.of(3L,4L,5L)),"mixed payload survives restart");
            check(!state.deposits.isEmpty()&&state.pads.size()==1&&state.machines.size()==1,"world hardware and mined record");
            check(state.dose.containsKey(pilot)&&state.zones.size()==1,"dose and zone restored");
            check(state.batches.size()==1,"batch restored");
            check(!state.computers.isEmpty()&&state.mounted.size()==1&&id(Launcher.at(w,BlockPos.of(state.pads.iterator().next())).getItem(0)).equals("icbm"),"computer and installed missile survive restart");
            check(AshLayers.waterSample(ashBase.north(9).above().east(5))!=0
                &&state.animalDose.get(new java.util.UUID(0,38)).value()==2,"water and animal contamination restored");
            check((state.ashActivity.getOrDefault(ashBase.above().asLong(),0L)&63)==24,"ash activity restored");
            check(AshLayers.contains(w,ashBase.above())&&w.getBlockState(ashBase.above()).is(Blocks.SNOW)
                &&AshLayers.contains(w,ashBase.east().above(6)),"ash depth and markers restored");
            check(state.deposits.contains(new BlockPos(-991,1,-991).asLong()),"shutdown ore saved");
            check(state.deposits.contains(new BlockPos(-990,1,-990).asLong()),"last-tick ore flushed");
            var profile=new GameProfile(pilot,"AshPilot");
            var observer=EntityPlayerMPFake.respawnFake(s,w,profile,ClientInformation.createDefault());
            var start=impact.pos().west(8);
            observer.fixStartingPosition=()->observer.snapTo(Vec3.atBottomCenterOf(start),-90,0);
            s.getPlayerList().placeNewPlayer(new FakeClientConnection(PacketFlow.SERVERBOUND),observer,CommonListenerCookie.createInitial(profile,false));
            p=observer;
            for(var q:BlockPos.betweenClosed(19,229,-5,29,229,5))block(q,Blocks.STONE);
            check(p.blockPosition().equals(start),"observer starts inside existing field");
            p.setGameMode(GameType.SURVIVAL);
            p.setItemSlot(EquipmentSlot.MAINHAND,make("counter"));
            give(p,"receiver");
            p.setYRot(-90);
            p.setXRot(0);
            check(has(p,"receiver"),"receiver in carried inventory");
            check(Effects.impactWarning(480).getString().equals("§c⚠ Impact • 24s")
                &&Effects.impactWarning(20).getString().equals("§c⚠ Impact • 1s"),"receiver only reveals countdown");
            // Control in clean air. Leave the main observer in the blast test.
            var patient=new GameProfile(UUID.randomUUID(),"AshPatient");
            var control=EntityPlayerMPFake.respawnFake(s,w,patient,ClientInformation.createDefault());
            var bed=home.west(256);
            control.fixStartingPosition=()->control.snapTo(Vec3.atBottomCenterOf(bed),0,0);
            s.getPlayerList().placeNewPlayer(new FakeClientConnection(PacketFlow.SERVERBOUND),control,CommonListenerCookie.createInitial(patient,false));
            block(bed.below(),Blocks.BEDROCK);
            untreated=control;
            control.setGameMode(GameType.SURVIVAL);
            check(Effects.field(control.position(),w.getGameTime())==0,"untreated control outside radiation");
            state.dose.put(control.getUUID(),35.);
            control.setHealth(1);
            control.heal(10);
            check(control.getHealth()==1,"untreated control cannot heal");
            return;
        }
        buildRemote();
        for(var q:BlockPos.betweenClosed(-6,229,-6,6,229,6))block(q,Blocks.STONE);
        var profile=new GameProfile(pilot,"AshPilot");
        var fake=EntityPlayerMPFake.respawnFake(s,w,profile,ClientInformation.createDefault());
        fake.fixStartingPosition=()->fake.snapTo(Vec3.atBottomCenterOf(home),0,0);
        s.getPlayerList().placeNewPlayer(new FakeClientConnection(PacketFlow.SERVERBOUND),fake,CommonListenerCookie.createInitial(profile,false));
        p=fake;
        move(home);
        p.setGameMode(GameType.SURVIVAL);
        testAirburst();
        testBurial();
        testShelter();
        testBoundary();
        block(home.west(),Blocks.CRAFTING_TABLE);
        testRecovery();
        testMedicine();
        testTable();
        supply("counter");
        s.getCommands().performPrefixedCommand(p.createCommandSourceStack(),"ash craft counter");
        check(has(p,"counter"),"registered /ash command");
        check(run(p,"help")==1&&run(p,"recipe")==1&&run(p,"recipe warhead")==1,"interactive guides");
        check(run(p,"craft warhead")==0,"no free warhead");
        for(String name:recipes.keySet()){
            var s1=make(name);
            check(s1.has(DataComponents.CONSUMABLE)==name.equals("antirad")&&s1.getItem()!=Items.PAPER&&s1.getItem()!=Items.ECHO_SHARD,"item use rules "+name);
            check(id(s1).equals(name)&&s1.get(DataComponents.ITEM_MODEL)!=null,"item "+name);
            if(name.equals("crystal"))continue;
            p.getInventory().clearContent();
            supply(name);
            check(run(p,"craft "+name)==1&&has(p,name),"survival assembly "+name);
        }
        p.getInventory().clearContent();
        give(p,"uranium");
        check(!pay(p,Map.of("uranium",2))&&has(p,"uranium"),"atomic failed transaction");
        give(p,"centrifuge");
        check(run(p,"deploy centrifuge")==1,"deploy centrifuge");
        check(Workshop.mass(java.util.List.of(2L,7L)).equals("2 kg / 7 kg U-235"),"payload mass");
        var legacy=make("crystal").copyWithCount(5);
        var customName=net.minecraft.core.component.DataComponents.CUSTOM_NAME;
        legacy.set(customName,net.minecraft.network.chat.Component.literal("§bDoomsdayFoundry §7/ §fRefined uranium crystal"));
        p.getInventory().setItem(8,legacy);
        Workshop.update(p,true);
        check(legacy.getCount()==5&&legacy.getHoverName().getString().contains("Uranium-235"),"legacy canisters");
        p.getInventory().removeItemNoUpdate(8);
        var hood=make("hood");
        var equip=net.minecraft.core.component.DataComponents.EQUIPPABLE;
        var leather=hood.get(equip);
        Workshop.appearance(hood,true);
        check(hood.get(equip).assetId().orElseThrow().equals(Workshop.SUIT),"hazmat pack");
        Workshop.appearance(hood,false);
        check(leather.equals(hood.get(equip)),"hazmat fallback");
        supply("crystal");
        check(run(p,"craft u235")==1&&run(p,"craft crystal")==0,"spin lock");
        var costs=new TreeMap<String,Map<String,Integer>>();
        recipes.forEach((id,inputs)->{
            var items=new TreeMap<String,Integer>();
            inputs.forEach((item,n)->items.put(item instanceof Item v
                ?net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(v).getPath():item.toString(),n));
            // The survival snapshot counts a usable pad, including its hand-built frame.
            if(id.equals("pad"))items.put("polished_blackstone",8);
            costs.put(id,items);
        });
        var delay=state.batches.get(near(p,Blocks.BLAST_FURNACE).asLong())-w.getGameTime();
        check(delay==1200,"live centrifuge delay");
        System.out.println("SURVIVAL_INPUTS "+gson.toJson(Map.of("recipes",costs,"batch_ticks",delay)));
        state.batches.replaceAll((k,v)->w.getGameTime());
        check(run(p,"craft u-235")==1&&has(p,"crystal"),"collect U-235");
        supply("crystal");
        check(run(p,"craft crystal")==1,"second batch");
        p.setYRot(180);
        give(p,"pad");
        check(run(p,"deploy pad")==0&&has(p,"pad"),"deploy command cannot create frame");
        var hub=p.blockPosition().relative(p.getDirection(),3);
        for(var q:BlockPos.betweenClosed(hub.offset(-1,0,-1),hub.offset(1,0,1)))
            if(!q.equals(hub))block(q,Blocks.POLISHED_BLACKSTONE);
        check(run(p,"deploy pad")==1,"deploy pad");
        block(hub.east(2),Blocks.REDSTONE_BLOCK);
        state.computers.add(hub.east(2).asLong());
        var server=(net.minecraft.server.dedicated.DedicatedServer)s;
        server.setSpawnProtectionRadius(16);
        var spawn=w.getRespawnData().pos();
        check(protectedAt(w,spawn.east(42),26)&&!protectedAt(w,spawn.east(43),26),"spawn blast margin");
        give(p,"missile");loadPad(hub,"missile");
        check(run(p,"launch missile "+(spawn.getX()+17)+" 100 "+spawn.getZ())==0&&state.mounted.containsKey(hub.asLong()),"protected boundary");
        server.setSpawnProtectionRadius(0);
        check(run(p,"launch missile 2049 230 -3")==0&&state.mounted.containsKey(hub.asLong()),"range failure costs nothing");
        check(run(p,"launch missile 2048 agl:-1 -3")==0&&run(p,"launch missile 2048 agl:385 -3")==0&&state.mounted.containsKey(hub.asLong()),"invalid heights preserve missile");
        check(run(p,"launch missile 2048 230 -3")==1&&!has(p,"missile"),"inclusive range");
        give(p,"icbm");loadPad(hub,"icbm");
        check(run(p,"launch icbm 0 999 0")==0&&run(p,"launch icbm 65537 150 -3")==0&&state.mounted.containsKey(hub.asLong()),
            "ICBM altitude and horizontal limit");
        check(run(p,"launch icbm 65536 150 -3")==1,"inclusive ICBM range");
        var longFlight=state.flights.getLast();
        give(p,"mirv");loadPad(hub,"mirv");
        check(run(p,"launch mirv 40 low 20 44 agl:73 20 48 extreme 20")==1&&state.flights.getLast().offsets().get(1)==73,"mixed altitude launch");
        state.flights.removeLast();
        check(longFlight.duration()==11222&&w.getChunkSource().getChunkNow(4096,-1)==null,"long flight avoids loading target on launch");
        give(p,"mirv");loadPad(hub,"mirv");
        check(run(p,"launch mirv 49152 120 -3 -49152 130 -3 0 140 49150")==0&&state.mounted.containsKey(hub.asLong()),
            "third MIRV target one block too far");
        check(run(p,"launch mirv 49152 120 -3 -49152 130 -3 0 140 49149")==1&&state.flights.getLast().duration()==8492,
            "independent MIRV targets at maximum range");
        give(p,"warhead");
        check(run(p,"arm")==0&&run(p,"arm confirm")==1&&!has(p,"warhead"),"standalone countdown");
        state.flights.clear();
        var inv=p.getInventory();
        inv.clearContent();
        supply("warhead");
        for(String invalid:List.of("0","-8","2.5","4","99999999999999999999"))
            check(run(p,"craft warhead "+invalid)==0&&count(p,"all")==3,"no partial debit "+invalid);
        check(run(p,"craft warhead 1")==1,"one crystal case");
        var held=selected(p,"warhead");
        check(amount(held,0)==1,"exact load");
        int slot=0;
        while(inv.getItem(slot)!=held)slot++;
        var swap=inv.getSelectedItem();
        inv.setItem(slot,swap);
        inv.setSelectedItem(held);
        check(run(p,"load all")==1&&amount(p.getMainHandItem(),0)==3,"add remaining crystals");
        inv.add(make("crystal").copyWithCount(64));
        inv.add(make("crystal").copyWithCount(17));
        check(run(p,"load 82")==0&&count(p,"all")==81,"insufficient top up atomic");
        check(run(p,"load 81")==1&&amount(p.getMainHandItem(),0)==84&&count(p,"all")==0,"cross stack load");
        check(run(p,"arm confirm")==1&&state.flights.removeLast().load(0)==84,"armed custom charge");
        check(Charge.of(3).scale==1&&Charge.of(3).radius==26,"legacy yield");
        for(int n=1;n<10000;n++){
            var c=Charge.of(n);var next=Charge.of(n+1);
            if(c.scale>=next.scale||c.slow>=next.slow||c.devastation()>next.devastation())throw new AssertionError("curve "+n);
        }
        var city=Charge.of(64);
        check(city.devastation()==2034&&Charge.compact(64).devastation()==146,"city footprint and legacy footprint");
        var savedFlight=gson.fromJson("{\"charges\":[64]}",Flight.class);
        check(savedFlight.charge(0).devastation()==146,"flight launched before upgrade retains scale");
        check(new Zone(impact,0,64,1,true).charge().fallout==351,"old zones keep footprint");
        check(city.fringe()==2712&&city.fallout>city.margin()&&city.ashReach()>=4*city.fallout,"outer bands beyond city");
        check(Scour.terrain(impact,city,0).scorch==2034,"city terrain scan");
        check(Charge.of(10000).devastation()>750,"biome footprint and monotonic curve");
        check(Scour.surface(Blocks.SAND,.8,1)==Blocks.GLASS,"fused sand");
        check(Scour.surface(Blocks.GRASS_BLOCK,.4,1)==Blocks.STONE,"exposed rock");
        check(Scour.surface(Blocks.GRASS_BLOCK,.2,1)==Blocks.COARSE_DIRT,"scorched soil");
        check(Scour.surface(Blocks.DIRT,.9,5)==Blocks.OBSIDIAN,"vitrified core");
        check(Scour.surface(Blocks.SAND,.1,0)==Blocks.SAND,"cool sand retains color");
        var pending=new Scour(new Point(home),24,w.getGameTime());
        check(!pending.step(w)&&pending.chunk==0&&pending.column==0,"terrain waits for wave");
        var scar=new Scour(new Point(home),Charge.of(10000).devastation(),0);
        var far=home.east(710);
        block(far,Blocks.STONE);
        block(far.above(),Blocks.OAK_LOG);
        for(int cx=0;cx<=44;cx++)w.getChunk(cx,0);
        check(scar.strip(w,710,0)>0&&w.getBlockState(far.above()).isAir(),"far surface removed");
        check(scar.strip(w,900,0)==0,"outside footprint untouched");
        block(far,Blocks.AIR);
        scar.chunk=38;scar.column=90;
        var resumed=gson.fromJson(gson.toJson(scar),Scour.class);
        check(resumed.chunk==38&&resumed.column==90&&resumed.order().equals(scar.order()),"resume surface sweep");
        inv.clearContent();
        supply("warhead");
        check(run(p,"craft warhead all")==1,"craft from inventory");
        give(p,"rocket");
        check(run(p,"craft missile")==1&&amount(selected(p,"missile"),0)==3,"missile load");
        give(p,"engine");give(p,"engine");inv.add(new ItemStack(Items.NETHERITE_INGOT,2));
        check(run(p,"craft icbm")==1,"upgrade missile");
        for(int n:new int[]{4,5}){
            supply("warhead");
            inv.add(make("crystal").copyWithCount(n-3));
            check(run(p,"craft warhead "+n)==1,"load "+n);
        }
        give(p,"guidance");give(p,"guidance");
        check(run(p,"craft mirv")==1,"mixed MIRV assembly");
        loadPad(hub,"mirv");
        check(run(p,"launch mirv 1 2 3 4 5 6 99999 8 9")==0&&state.mounted.containsKey(hub.asLong())&&state.flights.isEmpty(),"late invalid MIRV target");
        check(run(p,"launch mirv 32 230 0 88 230 0 144 230 0")==1,"three targets");
        var f=state.flights.getFirst();
        check(f.charges().equals(List.of(3L,4L,5L)),"payload order "+f.charges());
        for(int duration:new int[]{300,640,11222}){
            var dest=new Point((duration-300)*6+20,80,0);
            var demo=new Flight(new Point(0,65,0),List.of(dest),0,duration);
            var nose=Effects.path(demo,dest,0);
            var lift=Effects.path(demo,dest,20./duration);
            check(nose.equals(demo.start().center().add(0,3.4,0)),"mounted position");
            check(lift.x==nose.x&&lift.y>nose.y,"upright liftoff");
            check(Effects.path(demo,dest,40./duration).y-lift.y>lift.y-nose.y,"accelerating climb");
            check(Effects.path(demo,dest,.5).y>200,"high arc");
            check(Effects.path(demo,dest,1).distanceTo(dest.center())<1e-6,"landing position");
            check(Exhaust.burn(duration,5)==1&&Exhaust.burn(duration,duration/2)==0,"coast without exhaust");
        }
        for(int i=0;i<=100;i++){
            var a=Effects.path(f,f.targets().getFirst(),i*.01);
            var b=Effects.path(f,f.targets().getLast(),i*.01);
            check((a.distanceTo(b)<.00001)==(i<=50),"separation frame "+i);
        }
        give(p,"receiver");give(p,"counter");
        check(run(p,"scan site")==1,"locator");
        BlockPos ore=null;
        for(int i=-5;i<=5&&ore==null;i++)for(int j=-5;j<=5;j++){
            var q=Sites.vein(w.getSeed(),new ChunkPos(i,j));
            if(q!=null&&w.getBlockState(q).getBlock()==Blocks.DEEPSLATE_EMERALD_ORE){ore=q;break;}
        }
        check(ore!=null,"natural vein");
        move(ore.above());
        check(run(p,"scan ore")==1,"ore scan");
        for(var d:Direction.values())block(ore.relative(d),Blocks.DEEPSLATE);
        OreViews.refresh(w,p);
        check(!OreViews.viewers.get(p).containsKey(ore),"buried ore has no display");
        block(ore.above(),Blocks.AIR);
        OreViews.refresh(w,p);
        var shell=OreViews.viewers.get(p).get(ore);
        check(shell!=null&&shell.part().equals("vein"),"exposed uranium uses the vein model");
        check(Workshop.id(shell.display().getSlot(0).get()).equals("vein")
                &&Workshop.id(make("uranium")).equals("uranium"),"ore shell and raw item use distinct tags");
        var altered=new net.minecraft.util.Brightness(shell.light().block()==0?15:0,0);
        var relit=shell.relight(p,altered);
        check(relit.id()==shell.id()&&relit.light().equals(altered),"torch updates existing display");
        OreViews.viewers.get(p).put(ore,relit);
        OreViews.refresh(w,p);
        check(shell.equals(OreViews.viewers.get(p).get(ore)),"stable display between scans");
        move(home);
        OreViews.refresh(w,p);
        var nearby=OreViews.viewers.get(p);
        check(!nearby.containsKey(ore)&&nearby.keySet().stream().allMatch(q->q.closerToCenterThan(p.position(),40)),"remove displays out of range");
        for(String part:java.util.List.of("centrifuge","pad","deck"))
            check(nearby.values().stream().anyMatch(v->v.part().equals(part)),"workshop display "+part);
        move(ore.above());
        OreViews.refresh(w,p);
        check(OreViews.viewers.get(p).containsKey(ore),"uranium reappears on return");
        p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.DIAMOND_PICKAXE));
        check(p.gameMode.destroyBlock(ore)&&!state.deposits.contains(ore.asLong()),"mine ore through player game mode");
        check(!OreViews.viewers.get(p).containsKey(ore),"mining removes display immediately");
        check(!mine(w,p,ore),"spent vein cannot be recycled");
        block(ore,Blocks.DEEPSLATE_EMERALD_ORE);
        OreViews.refresh(w,p);
        check(!OreViews.viewers.get(p).containsKey(ore),"vanilla emerald ore has no uranium display");
        check(p.gameMode.destroyBlock(ore)&&!state.deposits.contains(ore.asLong()),"ordinary ore stays ordinary");
        check(make("tainted").getItem()!=Items.ECHO_SHARD,"no echo shard conversion");
        for(int i=0;i<2;i++){
            var q=Sites.vault(w.getSeed(),6+i,0);
            check(Sites.pad(w,q)&&Sites.loaded(w,q),"generated silo "+i);
            move(q.east(2).above());
            block(q.east(2),Blocks.REDSTONE_BLOCK);
            state.computers.add(q.east(2).asLong());
            check(q.equals(nearestSignal(w,q,true)),"intact silo signal "+i);
            var stored=new LaunchPanel.Session(w,q,q.east(2),"site");
            check(stored.title().contains("Silo missile")&&stored.summary.contains("65,536 blocks")&&stored.loads[0]==3,"silo readout");
            check(run(p,"launch site "+(q.getX()+65537)+" 230 0")==0
                &&!state.silentSites.contains(q.asLong()),"failed launch keeps signal "+i);
            check(run(p,i==0?"salvage":"launch site "+q.getX()+" 230 0")==1&&!Sites.loaded(w,q),"consume silo "+i);
            check(state.silentSites.contains(q.asLong()),"signal cleared on use "+i);
            check(!q.equals(nearestSignal(w,q,true)),"spent site skipped while loaded "+i);
            check(run(p,"salvage")==0,"spent site "+i);
        }
        check(has(p,"guidance")&&has(p,"frame")&&has(p,"engine")&&has(p,"crystal"),"salvaged parts");
        var damaged=Sites.vault(w.getSeed(),-6,0);
        block(damaged.east(),Blocks.AIR);
        check(!damaged.equals(nearestSignal(w,damaged,true))&&state.silentSites.contains(damaged.asLong()),
            "broken pad silences intact missile");
        block(damaged.east(),Blocks.POLISHED_BLACKSTONE);
        check(damaged.equals(nearestSignal(w,damaged,true))&&!state.silentSites.contains(damaged.asLong()),
            "repair restores signal");
        block(damaged.above(4),Blocks.AIR);
        check(!damaged.equals(nearestSignal(w,damaged,true)),"incomplete missile skipped");
        var unseen=Sites.vault(w.getSeed(),-12,0);
        block(unseen.above(),Blocks.AIR); // No receiver scan before unload.
        state.flights.removeLast();
        state.flights.add(new Flight(new Point(home),List.of(new Point(4900,120,2000)),w.getGameTime(),301));
        move(home);
        waveTest();
        livingWaveTest();
        var c=impact.center();
        var end=c.add(22,0,0);
        w.getChunk(3,0);
        block(impact.pos().east(4),Blocks.LIGHT);
        var farEye=c.add(1200,0,0);
        var distantWall=BlockPos.containing(farEye).west();
        w.getChunk(distantWall.getX()>>4,distantWall.getZ()>>4);
        check(Effects.sight(w,c,farEye),"distant cue crosses empty terrain");
        block(distantWall,Blocks.STONE);
        check(!Effects.sight(w,c,farEye),"distant observer behind wall");
        block(distantWall,Blocks.AIR);
        check(Blast.cover(w,c,end,false)==1,"flash light blocks transmit the blast");
        block(impact.pos().east(4),Blocks.AIR);
        for(int i=1;i<=14;i++){
            block(impact.pos().east(i),Blocks.STONE);
            if(i==2)check(Blast.cover(w,c,end,false)>.8&&Blast.cover(w,c,end,true)==0,"low hill transmits wind but shades light");
        }
        check(Blast.cover(w,c,end,false)==0,"thick stone shields");
        check(!Effects.sight(w,c,farEye)&&!Effects.sight(w,c,end),"source cover shields both ranges");
        check(Effects.glare(1,20)>Effects.glare(.4,20)&&Effects.glare(-1,20)==0,"directional glare");
        for(int d=0;d<96;d++){
            state.zones.clear();
            state.zones.add(new Zone(impact,w.getGameTime()));
            double r=Effects.field(c.add(d,0,0),w.getGameTime());
            check(r>Effects.field(c.add(d+1,0,0),w.getGameTime())&&r>Effects.field(c.add(d,0,0),w.getGameTime()+500),"gradient "+d);
        }
        testAsh();
        testAshEcology();
        testDecay();
        testWildlife();
        var original=state.zones;
        state.zones=new Fallout();
        for(long count:new long[]{1,3,48,200,10000}){
            var charge=Charge.of(count);
            var start=(long)Math.ceil(140*charge.slow);
            state.zones.clear();
            state.zones.add(new Zone(impact,0,count));
            check(Effects.ashCount(c,0)==0&&Effects.ashCount(c,start-1)==0,"ash waits "+count);
            check(Effects.ashCount(c,start)==1&&Effects.ashCount(c,start+1)<36,"soft ash onset "+count);
            check(Effects.ashCount(c,start+300)==36&&Effects.ashCount(c.add(charge.fallout,0,0),start+300)>0,"local snowfall "+count);
            int reach=charge.ashReach(),east=reach*3/4;
            var observer=c.add(east,0,0);
            long arrival=start+(long)Math.ceil((east-charge.fallout)/2.);
            check(Effects.ashCount(observer,arrival-1)==0,"wind travel delay "+count);
            int remote=Effects.ashCount(observer,arrival+300);
            check(remote>0&&remote<36&&Effects.field(observer,arrival+300)==0,"distant ash outside primary field "+count);
            check(Effects.ashCount(c.add(-east,0,0),arrival+300)==0,"wind direction "+count);
            check(Effects.ashCount(c.add(reach,0,0),arrival+300)==0,"ash boundary "+count);
            check(Effects.ashCount(observer,arrival+charge.ashDuration())==0,"wind clears "+count);
            check(Effects.ashCount(observer.add(0,100,0),arrival+300)==remote,"ash follows terrain "+count);
            long stop=start+charge.ashDuration();
            check(Effects.ashCount(c,stop-1)==1&&Effects.ashCount(c,stop)==0,"ash duration "+count);
            state.zones.add(new Zone(impact,start+300,count));
            check(Effects.ashCount(c,start+300)==36,"new burst preserves existing ash "+count);
            check(Effects.ashCount(c,stop)==36&&Effects.ashCount(c,stop+start+300)==0,"later field outlasts first "+count);
            state.zones.removeFirst();
            check(Effects.ashCount(c,start+300)==0,"new burst still waiting "+count);
        }
        testBlastDrops();
        testBuildings();
        testTerrainCover();
        testVegetation();
        state.zones=original;
        block(home.east(2),Blocks.WATER);
        check(run(p,"scan water")==1,"water sample");
        block(home.east(2),Blocks.AIR);
        var meterRandom=net.minecraft.util.RandomSource.create(421);
        double previous=-1;
        for(double rate:new double[]{0,.1,1,10,50,150,300,360}){
            int sum=0,lowest=8,highest=0;
            for(int i=0;i<20000;i++){
                int n=Effects.clicks(rate/360,meterRandom);
                lowest=Math.min(lowest,n);
                highest=Math.max(highest,n);
                sum+=n;
            }
            double cps=sum/1000.;
            check(lowest==0&&highest<=8&&cps>previous,"variable clicks at "+rate+" Sv/h: "+cps);
            if(rate==0)check(cps>.15&&cps<.4&&Effects.background(0)>0&&Effects.background(0)<Effects.TRACE
                &&Effects.background(0)!=Effects.background(100),"sparse background");
            if(rate==300)check(cps>80&&cps<95,"dense Geiger crackle");
            previous=cps;
        }
        for(int i=0;i<5;i++){
            double dose=Effects.uptake(1,i,false);
            check(dose>0&&dose>=(i==0?1:.19)&&Effects.uptake(1,i,true)>dose,"water and suit "+i);
        }
        var cow=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        cow.snapTo(c,0,0);
        var beef=cow.spawnAtLocation(w,new ItemStack(Items.BEEF,2));
        check(id(beef.getItem()).equals("tainted")&&beef.getItem().getCount()==2&&!beef.getItem().has(DataComponents.FOOD),"inedible meat drop");
        cow.snapTo(c.add(110,0,0),0,0);
        check(cow.spawnAtLocation(w,Items.BEEF).getItem().getItem()==Items.BEEF,"clean meat outside");
        state.dose.put(pilot,26.0);
        p.setItemSlot(EquipmentSlot.OFFHAND,make("counter"));
        for(String id:List.of("hood","coat","pants","boots")){
            ItemStack piece=make(id);
            p.setItemSlot(p.getEquipmentSlotForItem(piece),piece);
        }
        check(Effects.suit(p)==4,"equipped suit");
        for(int x:new int[]{32,88,144}){
            var q=new BlockPos(x,230,0);
            block(q,Blocks.STONE);
            block(q.above(2),Blocks.BEDROCK);
            block(q.above(30),Blocks.STONE);
        }
        save();
    }
    void livingWaveTest(){
        var origin=new Point(home.above(55));
        var c=origin.center();
        var charge=Charge.compact(200);
        int radius=charge.margin();
        check(radius==494&&radius>=charge.fringe()&&radius>=charge.waveRadius(),"damage covers outer footprint");
        var wave=new Shockwave(origin,charge.waveRadius(),0,radius);
        var cow=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        var bee=EntityTypes.BEE.create(w,EntitySpawnReason.COMMAND);
        var shielded=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        var edge=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        var outside=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        cow.snapTo(c.add(402,0,0),0,0);
        bee.snapTo(c.add(440,0,0),0,0);
        shielded.snapTo(c.add(0,0,402),0,0);
        edge.snapTo(c.add(radius,0,0),0,0);
        outside.snapTo(c.add(radius+1,0,0),0,0);
        for(int i=2;i<15;i++)block(origin.pos().south(i),Blocks.STONE);
        List<LivingEntity> group=List.of(cow,bee,shielded,edge,outside);
        wave.affect(w,200,group);
        check(cow.getHealth()==cow.getMaxHealth()&&cow.getDeltaMovement().lengthSqr()==0,"no early damage or wind");
        wave.affect(w,201,group);
        float health=cow.getHealth();
        var motion=cow.getDeltaMovement();
        var exposed=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        var partial=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        exposed.snapTo(c.add(400,0,0),0,0);
        partial.snapTo(c.add(-400,0,0),0,0);
        for(int i=2;i<8;i++)block(origin.pos().west(i),Blocks.STONE);
        var comparison=new Shockwave(origin,charge.waveRadius(),0,radius);
        comparison.affect(w,200,List.of(exposed,partial));
        check(exposed.getHealth()==0&&exposed.getDeltaMovement().x>2,"lethal at 400 blocks");
        double impulse=-partial.getDeltaMovement().x;
        check(partial.getHealth()>0&&partial.getHealth()<shielded.getHealth()&&
            impulse>shielded.getDeltaMovement().z&&impulse<exposed.getDeltaMovement().x,"partial cover reduces damage and push");
        for(int i=2;i<8;i++)block(origin.pos().west(i),Blocks.AIR);
        check(health==0&&motion.x>2,"outer forest hit and push");
        check(shielded.getHealth()>health&&shielded.getHealth()<shielded.getMaxHealth()&&
            shielded.getDeltaMovement().z>0&&shielded.getDeltaMovement().z<motion.x,"terrain reduces both effects");
        wave=gson.fromJson(gson.toJson(wave),Shockwave.class);
        float sheltered=shielded.getHealth();
        shielded.snapTo(c.add(440,0,0),0,0);
        shielded.setDeltaMovement(motion);
        wave.affect(w,220,group);
        check(shielded.getHealth()==sheltered&&shielded.getDeltaMovement().equals(motion),"no duplicate after save and movement");
        check(bee.getHealth()<bee.getMaxHealth()&&bee.getMaxHealth()-bee.getHealth()<cow.getMaxHealth()-health&&
            bee.getDeltaMovement().x>0&&bee.getDeltaMovement().x<motion.x,"bee hit with distance falloff");
        wave.affect(w,247,group);
        check(edge.getHealth()<edge.getMaxHealth()&&edge.getDeltaMovement().x>0,"last affected block");
        check(outside.getHealth()==outside.getMaxHealth()&&outside.getDeltaMovement().lengthSqr()==0,"outside wave");
        var standing=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        var support=origin.pos().east(radius);
        w.getChunk(support.getX()>>4,support.getZ()>>4);
        block(support,Blocks.STONE);
        standing.snapTo(Vec3.atBottomCenterOf(support.above()),0,0);
        standing.setOnGround(true);
        wave.affect(w,247,List.of(standing));
        check(standing.distanceToSqr(c)>radius*radius&&standing.getHealth()<standing.getMaxHealth(),
            "feet above last damaged surface");
        block(support,Blocks.AIR);
        var moving=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        moving.snapTo(c.add(399,0,0),0,0);
        moving.xo=c.x+404;moving.yo=c.y;moving.zo=c.z;
        wave.affect(w,201,List.of(moving));
        check(moving.getHealth()<moving.getMaxHealth(),"inward motion crosses wave");
        var late=EntityTypes.COW.create(w,EntitySpawnReason.COMMAND);
        late.snapTo(c.add(390,0,0),0,0);
        late.xo=late.getX();late.yo=late.getY();late.zo=late.getZ();
        wave.affect(w,201,List.of(late));
        check(late.getHealth()==late.getMaxHealth(),"no late damage behind wave");
        float first=edge.getHealth();
        new Shockwave(origin,charge.waveRadius(),0,radius).affect(w,247,group);
        check(edge.getHealth()<first,"overlapping waves damage independently");
        var legacy=gson.fromJson(gson.toJson(new Shockwave(origin,48,0)),Shockwave.class);
        legacy.affect(w,220,group);
        check(shielded.getHealth()==sheltered,"legacy wave does not replay old hit");
        for(int i=2;i<15;i++)block(origin.pos().south(i),Blocks.AIR);
    }
    void verifySignals(String phase){
        for(int i:new int[]{6,7,-6,-12}){
            var q=Sites.vault(w.getSeed(),i,0);
            var pos=ChunkPos.containing(q);
            check(w.getChunkSource().getChunkNow(pos.x(),pos.z())==null,phase+" silo unloaded "+i);
            check(state.silentSites.contains(q.asLong()),phase+" remembered inactive silo "+i);
            var next=nearestSignal(w,q,true);
            check(next!=null&&!next.equals(q)&&!state.silentSites.contains(next.asLong()),
                phase+" selects another silo "+i);
            check(w.getChunkSource().getChunkNow(pos.x(),pos.z())==null,phase+" scan leaves silo unloaded "+i);
        }
        var remote=Sites.vault(w.getSeed(),-40,40);
        check(remote.equals(nearestSignal(w,remote,true)),"unvisited prediction "+phase);
        check(w.getChunkSource().getChunkNow(remote.getX()>>4,remote.getZ()>>4)==null,"prediction loads no terrain "+phase);
    }
    static final BlockPos remote=new BlockPos(12004,240,12004);
    static final Point epicentre=new Point(remote.west(44));
    void buildRemote(){
        block(remote,Blocks.GLASS);
        block(remote.east(32),Blocks.GLASS);
        block(remote.east(32).south(),Blocks.GLASS);
        block(remote.east(32).south(2),Blocks.GLASS);
        block(remote.east(),Blocks.WOOL.white());
        block(remote.south(8),Blocks.GLASS_PANE);
        block(remote.east(8),Blocks.TINTED_GLASS);
        // Shield only the pane. The wall lies in a different chunk.
        for(int i=12;i<=26;i++)for(int z=2;z<=5;z++)
            block(epicentre.pos().offset(i,0,z),Blocks.STONE);
    }
    boolean waiting(){
        var jobs=state.deferred.get(ChunkPos.pack(remote));
        return jobs!=null&&jobs.stream().anyMatch(d->d.origin.equals(epicentre));
    }
    void leaveRemote(){
        check(w.getChunkSource().getChunkNow(750,750)==null,"test structure unloaded");
        var old=gson.toJsonTree(state).getAsJsonObject();
        old.remove("deferred");
        old.remove("silentSites");
        old.remove("debris");
        var restored=new Store(List.of(old.toString())).contents;
        check(restored.silentSites.isEmpty(),"legacy save starts with unknown silo signals");
        check(restored.debris.isEmpty()&&restored.deferred.isEmpty()&&restored.ready.isEmpty()&&restored.waves.size()==state.waves.size()
            &&restored.flights.size()==state.flights.size(),"pre-queue save retains active waves and flights");
        var wave=new Shockwave(epicentre,64,w.getGameTime()-24,64);
        wave.step(w,w.getGameTime(),Long.MAX_VALUE);
        check(waiting()&&wave.active(w.getGameTime()),"unloaded structure queued during active wave");
        check(w.getChunkSource().getChunkNow(750,750)==null,"wave leaves target unloaded");
        state.waves.add(wave);
        // Simulate a previously scanned section unloading before its exact hits.
        var known=remote.east(32);
        var listed=new Shockwave(new Point(known.west(10)),32,w.getGameTime()-6);
        listed.scan.chunk=listed.scan.order().size();
        listed.arrivals.put(6,new ArrayDeque<>(List.of(known.asLong(),known.south().asLong())));
        listed.queued=2;
        check(w.getChunkSource().getChunkNow(752,750)==null,"arrival target unloaded");
        listed.step(w,w.getGameTime(),Long.MAX_VALUE);
        var batch=state.deferred.get(ChunkPos.pack(known));
        check(batch.stream().anyMatch(j->j.section<0&&j.blocks.size()==2),"unloaded hits grouped by chunk");
        var job=batch.getFirst();
        job.cursor=new DeferredWave.Cursor(known.asLong(),3,1.25);
        var resumed=new Store(data.parts()).contents.deferred.get(ChunkPos.pack(known)).getFirst();
        check(job.cursor.equals(resumed.cursor),"partial cover trace survives save");
        job.cursor=null;
    }
    void returnRemote(MinecraftServer s){
        check(waiting(),"deferred structure restored");
        check(w.getChunkSource().getChunkNow(750,750)==null,"restart does not load skipped target");
        w.setRespawnData(net.minecraft.world.level.storage.LevelData.RespawnData.of(
            Level.OVERWORLD,remote.east(8),0,0));
        ((net.minecraft.server.dedicated.DedicatedServer)s).setSpawnProtectionRadius(2);
        w.setChunkForced(750,750,true);
        w.setChunkForced(752,750,true);
        check(w.getBlockState(remote).is(Blocks.GLASS)&&w.getBlockState(remote.east()).is(Blocks.WOOL.white()),
            "structure intact before deferred work");
    }
    void waveTest(){
        var q=home.above(40);
        var wave=new Shockwave(new Point(q),48,0);
        for(int i=-4;i<=4;i++){w.getChunk(i,0);w.getChunk(0,i);}
        block(q.east(30),Blocks.GLASS);
        block(q.east(32),Blocks.STAINED_GLASS_PANE.red());
        block(q.west(32),Blocks.WOOL.white());
        block(q.west(40),Blocks.WOOL.white());
        block(q.south(48),Blocks.TINTED_GLASS);
        block(q.south(49),Blocks.GLASS);
        block(q.above(31),Blocks.STONE);
        block(q.north(30),Blocks.GLASS_PANE);
        for(int i=3;i<=16;i++)block(q.north(i),Blocks.STONE);
        for(int t=0;t<15;t++)wave.step(w,t,Long.MAX_VALUE);
        check(w.getBlockState(q.east(30)).is(Blocks.GLASS),"wave not early");
        wave=gson.fromJson(gson.toJson(wave),Shockwave.class);
        wave.step(w,15,Long.MAX_VALUE);
        check(w.getBlockState(q.east(30)).isAir()&&w.getBlockState(q.east(32)).is(Blocks.STAINED_GLASS_PANE.red()),"glass breaks on arrival after reload");
        wave.step(w,16,Long.MAX_VALUE);
        check(w.getBlockState(q.east(32)).isAir()&&w.getBlockState(q.west(32)).isAir(),"pane and wool broken");
        boolean done=false;
        for(int t=17;t<=35&&!done;t++)done=wave.step(w,t,Long.MAX_VALUE);
        check(done&&wave.queued==0,"wave queue drained");
        check(w.getBlockState(q.north(30)).is(Blocks.GLASS_PANE),"pane behind stone survives");
        check(w.getBlockState(q.south(48)).isAir()&&w.getBlockState(q.south(49)).is(Blocks.GLASS),"glass range boundary");
        check(w.getBlockState(q.west(40)).is(Blocks.WOOL.white())&&w.getBlockState(q.above(31)).is(Blocks.STONE),"soft range and solid material");
    }
    void supply(String name){
        recipes.get(name).forEach((k,n)->p.getInventory().add(k instanceof Item i?new ItemStack(i,n):make((String)k).copyWithCount(n)));
    }
    public void onTick(MinecraftServer s){
        if(ended)return;
        try{
            if(++tick==5)setup(s);
            if(!restart&&tick==60){
                var inv=p.getInventory();
                var backup=new ArrayList<ItemStack>();
                for(int i=0;i<inv.getContainerSize();i++)backup.add(inv.getItem(i).copy());
                testSalvage();
                testWater();
                for(int i=0;i<inv.getContainerSize();i++)inv.setItem(i,backup.get(i));
            }
            if(!restart&&tick>=10&&tick<=55)testTorch();
            if(tick<(restart?35:70))return; // Let join protection expire.
            if(!restart){
                check(Model.active.values().stream().anyMatch(g->g[0]!=null&&g[0].viewers.contains(p)&&g[0].parts.size()==6),"animated displays tracked");
                check(p.hasEffect(MobEffects.NAUSEA)&&p.hasEffect(MobEffects.WEAKNESS),"sickness on tick");
                check(state.dose.get(pilot)>26,"residual dose");
                Sites.deposits.add(new BlockPos(-990,1,-990).asLong());
                var distant=new Shockwave(new Point(p.blockPosition().west(401)),48,w.getGameTime()-201,494);
                float before=p.getHealth();
                double vx=p.getDeltaMovement().x;
                distant.affect(w,w.getGameTime(),List.of(p));
                check(p.getHealth()<before&&p.getDeltaMovement().x>vx,"distant survival player hit and pushed "+before+" -> "+p.getHealth()+" velocity "+vx+" -> "+p.getDeltaMovement().x);
                state.waves.add(distant);
                verifySignals("unload");
                leaveRemote();
                var atSave=Sites.vault(w.getSeed(),18,0);
                block(atSave.above(),Blocks.AIR);
                check(Sites.openSites.contains(atSave)&&!state.silentSites.contains(atSave.asLong()),
                    "damaged silo still loaded before save");
                var savedMount=Launcher.at(w,BlockPos.of(state.pads.iterator().next()));
                savedMount.setItem(0,make("icbm"));
                savedMount.commit();
                s.saveAllChunks(true,false,false);
                check(state.silentSites.contains(atSave.asLong()),"save observes loaded silo without scan");
                check(state.deposits.contains(new BlockPos(-990,1,-990).asLong()),"save hook drains generation queue");
                Sites.deposits.add(new BlockPos(-991,1,-991).asLong());
            }else{
                if(tick%20==0)System.out.println("OBSERVER "+tick+" "+p.position()+" hp="+p.getHealth()+" hits="+state.zones.size()+" cover="+Blast.cover(w,impact.center(),p.getEyePosition(),false));
                if(waiting()||state.deferred.containsKey(ChunkPos.pack(remote.east(32)))){
                    if(tick>600)throw new AssertionError("Loaded deferred wave did not drain");
                    return;
                }
                if(!state.waves.isEmpty()||!state.flights.isEmpty()||!state.scars.isEmpty()||!state.blasts.isEmpty()||!state.lights.isEmpty())return;
                check(w.getBlockState(remote.east(32)).isAir()&&w.getBlockState(remote.east(32).south()).isAir(),
                    "listed hits applied on load");
                check(w.getBlockState(remote.east(32).south(2)).is(Blocks.GLASS),"listed hits skip unqueued glass");
                check(w.getBlockState(remote).isAir()&&w.getBlockState(remote.east()).isAir(),"glass and wool broken on return");
                check(w.getBlockState(remote.south(8)).is(Blocks.GLASS_PANE),"deferred pane behind wall survives");
                check(w.getBlockState(remote.east(8)).is(Blocks.TINTED_GLASS),"deferred spawn protection");
                check(!untreated.isAlive()&&!state.dose.containsKey(untreated.getUUID()),"untreated sickness fatal outside field");
                check(!p.isAlive()&&!state.dose.containsKey(pilot),"unshielded observer killed and dose cleared "+p.position()+" health "+p.getHealth()+" dose "+state.dose.get(pilot));
                check(Model.active.isEmpty(),"spent missile display cleanup");
                check(dropped(recoveryChest,Items.AMETHYST_SHARD)==47&&debris(recoveryChest).stream()
                    .filter(e->e.getItem().is(Items.AMETHYST_SHARD))
                    .allMatch(e->e.isPermanentlyInvulnerable()&&e.getAge()==Short.MIN_VALUE),
                    "chest contents survive restart with protection");
                check(state.zones.size()==5&&state.zones.stream().anyMatch(z->z.at().x()==4900),"all reentry impacts processed");
                for(int x:new int[]{32,88,144}){
                    var q=new BlockPos(x,230,0);
                    check(w.getBlockState(q).isAir(),"crater "+x);
                    check(w.getBlockState(q.above(2)).getBlock()==Blocks.BEDROCK,"bedrock "+x);
                    check(w.getBlockState(q.above(30)).getBlock()==Blocks.STONE,"vertical falloff "+x);
                }
                check(w.getBlockState(impact.pos().east(14)).getBlock()==Blocks.STONE,"deep cover survived");
            }
            ended=true;
            System.out.println("PROBE COMPLETE "+(restart?"restart":"field"));
        }catch(Throwable e){
            ended=true;e.printStackTrace();System.out.println("ASH FAIL PROBE COMPLETE");
        }
    }
}
