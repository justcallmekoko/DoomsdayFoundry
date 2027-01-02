package ashfall;
import carpet.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;
import java.nio.file.*;
import java.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.server.level.ServerLevel;
import static net.minecraft.world.level.block.Blocks.*;
import static ashfall.Ashfall.*;

// Temporary test extension. Read terrain independently of the sweep and animate the spectator.
public class Survey implements ModInitializer,CarpetExtension {
    boolean hit,finished,scaleReported;
    int orbit;
    int logs=-1,leaves=-1;
    final List<Mob> herd=new ArrayList<>();
    boolean staged;
    int offset;
    void place(ServerLevel w,Mob m,double x,double y,double z,float yaw){
        m.snapTo(x+offset,y+(offset>0?8:0),z);
        m.setYRot(yaw);
        m.setYHeadRot(yaw);
        m.setYBodyRot(yaw);
        m.setNoAi(true);
        m.setNoGravity(true);
        m.setPersistenceRequired();
        w.addFreshEntity(m);
        herd.add(m);
    }
    void animals(ServerLevel w){
        try{offset=Integer.parseInt(Files.readString(Path.of("mobs.now")));}catch(Exception e){throw new IllegalStateException(e);}
        // Keep the camera's sightline open in the disposable test world.
        for(int x=201;x<=211;x++)for(int z=366;z<=376;z++){
            var q=new BlockPos(x+offset,offset>0?77:69,z);
            for(int h=1;h<=(offset>0?15:4);h++)w.setBlock(q.above(h),AIR.defaultBlockState(),2);
            w.setBlock(q,GRASS_BLOCK.defaultBlockState(),2);
        }
        if(Files.exists(Path.of("side.now"))){
            for(var q:BlockPos.betweenClosed(200,70,361,214,75,365))w.setBlock(q,AIR.defaultBlockState(),2);
        }
        var reason=EntitySpawnReason.COMMAND;
        place(w,EntityTypes.COW.create(w,reason),204.5,70,367.5f,-35);
        place(w,EntityTypes.SHEEP.create(w,reason),202.5,70,371.5f,40);
        place(w,EntityTypes.PIG.create(w,reason),205.5,70,375.0f,155);
        place(w,EntityTypes.BEE.create(w,reason),206.0,72.2,369.8f,-40);
        place(w,EntityTypes.BEE.create(w,reason),204.0,72.4,373.8f,80);
        staged=true;
        System.out.println("MOBS ready");
    }
    // Sample only the fully loaded chunks around the distant camera.
    void census(ServerLevel w){
        var counts=new TreeMap<String,Integer>();
        int chunks=0, veins=0, uranium=0;
        var camera=w.players().getFirst().chunkPosition();
        for(int x=camera.x()-20;x<=camera.x()+20;x++)for(int z=camera.z()-20;z<=camera.z()+20;z++){
            var chunk=w.getChunkSource().getChunkNow(x,z);
            if(chunk==null)continue;
            chunks++;
            var v=Sites.vein(w.getSeed(),chunk.getPos());
            int found=0;
            if(v!=null)for(var q:List.of(v,v.east())){
                if(state.deposits.contains(q.asLong())&&chunk.getBlockState(q).is(DEEPSLATE_EMERALD_ORE))found++;
            }
            if(found>0)veins++;
            uranium+=found;
            for(var section:chunk.getSections()){
                if(section.hasOnlyAir())continue;
                section.getStates().count((block,n)->{
                    var id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block.getBlock()).getPath();
                    if(id.endsWith("_ore"))counts.merge(id.replace("deepslate_",""),n,Integer::sum);
                });
            }
        }
        counts.merge("emerald_ore",-uranium,Integer::sum);
        counts.put("uranium_ore",uranium);
        System.out.println("CENSUS chunks="+chunks+" veins="+veins+" blocks="+counts);
    }
    void cave(ServerLevel w){
        var q=state.deposits.stream().map(BlockPos::of)
            .filter(b->Math.abs(b.getX())<65&&Math.abs(b.getZ())<65)
            .filter(b->w.getBlockState(b).is(DEEPSLATE_EMERALD_ORE))
            .sorted(Comparator.comparingDouble(b->b.distSqr(BlockPos.ZERO)))
            .findFirst().orElseThrow();
        for(var b:BlockPos.betweenClosed(q.offset(-8,-2,-6),q.offset(6,4,0))){
            if(b.equals(q))continue;
            var block=b.getZ()==q.getZ()||b.getY()<=q.getY()-1||b.getY()>=q.getY()+3?DEEPSLATE:AIR;
            w.setBlock(b,block.defaultBlockState(),2);
        }
        w.setBlock(q.west(2),DEEPSLATE_EMERALD_ORE.defaultBlockState(),2);
        for(int i:new int[]{-3,1})w.setBlock(q.offset(i,1,-1),LIGHT.defaultBlockState(),2);
        System.out.println("CAVE "+q.getX()+" "+q.getY()+" "+q.getZ());
    }
    int page;
    void catalog(ServerLevel w){
        if(page==0){
            var v=Sites.vault(w.getSeed(),0,0);
            System.out.println("VAULT "+v.getX()+" "+v.getY()+" "+v.getZ());
        }
        try{
            int requested=Integer.parseInt(Files.readString(Path.of("catalog.now")));
            if(requested<=page)return;
            if(requested<4){
                int n=0;
                var keys=Files.readAllLines(Path.of("page"+requested));
                for(var e:w.getAllEntities())if(e instanceof Display.ItemDisplay item){
                    int index=(int)Math.round((7.1-e.getX())/3.3)+(e.getY()<200?5:0);
                    var key=keys.get(index);
                    var stack=key.equals("deck")?Workshop.panel(key,POLISHED_BLACKSTONE.asItem()):Workshop.make(key);
                    if(List.of("missile","warhead","icbm").contains(key))Workshop.stamp(stack,List.of(7L));
                    if(key.equals("mirv"))Workshop.stamp(stack,List.of(1L,4L,7L));
                    if(item.getSlot(0).set(stack))n++;
                }
                if(n!=10)return;
            }else{
                var q=Sites.vault(w.getSeed(),0,0);
                if(!Sites.loaded(w,q)||!Sites.pad(w,q))return;
                for(var b:BlockPos.betweenClosed(q.offset(-10,0,-10),q.offset(10,7,4))){
                    var delta=b.subtract(q);
                    if(Math.abs(delta.getX())<=1&&Math.abs(delta.getZ())<=1)continue;
                    w.setBlock(b,(delta.getY()==0||delta.getZ()==4?DEEPSLATE_TILES:AIR).defaultBlockState(),2);
                }
                for(int x=-8;x<=8;x+=2)for(int z=-5;z<=3;z+=2)w.setBlock(q.offset(x,5,z),LIGHT.defaultBlockState(),2);
                var m=q.offset(3,1,0);
                w.setBlock(m,BLAST_FURNACE.defaultBlockState(),2);
                state.machines.add(m.asLong());
                for(int x:new int[]{-3,-4}){
                    var a=new net.minecraft.world.entity.decoration.ArmorStand(w,q.getX()+x+.5,q.getY()+1,q.getZ()+.5);
                    a.setYRot(x==-3?180:0);
                    a.setYBodyRot(a.getYRot());
                    for(var id:List.of("hood","coat","pants","boots")){
                        var stack=Workshop.make(id);
                        Workshop.appearance(stack,w.getServer().isResourcePackRequired());
                        a.setItemSlot(stack.get(net.minecraft.core.component.DataComponents.EQUIPPABLE).slot(),stack);
                    }
                    w.addFreshEntity(a);
                }
            }
            page=requested;
            System.out.println("PAGE "+page);
        }catch(java.io.IOException ex){throw new RuntimeException(ex);}
    }
    public void onInitialize(){CarpetServer.manageExtension(this);}
    // Disposable survival walkthrough. Only vanilla supplies are stocked.
    int reel=-1;
    List<BlockPos> ore;
    void view(ServerPlayer p,double x,double y,double z,double yaw,double pitch){
        p.teleportTo(p.level(),x,y,z,Set.of(),(float)yaw,(float)pitch,true);
    }
    void hold(ServerPlayer p,String id){
        var inv=p.getInventory();
        for(int i=0;i<36;i++)if(Workshop.id(inv.getItem(i)).equals(id)){
            var prev=inv.getItem(0);
            inv.setItem(0,inv.getItem(i));
            inv.setItem(i,prev);
            return;
        }
        throw new IllegalStateException("Missing "+id);
    }
    void step(ServerPlayer p,String command,String show){
        if(run(p,command)!=1)throw new IllegalStateException(command);
        if(show!=null)hold(p,show);
        System.out.println("FILM "+reel+" "+p.level().getGameTime()+" "+command);
    }
    void workshop(ServerLevel w,ServerPlayer p){
        if(reel==-1){
            ore=state.deposits.stream().map(BlockPos::of)
                .filter(q->Math.abs(q.getX())<75&&Math.abs(q.getZ())<75&&w.getBlockState(q).is(DEEPSLATE_EMERALD_ORE))
                .sorted(Comparator.comparingDouble(q->q.distSqr(BlockPos.ZERO))).limit(4).toList();
            if(ore.size()!=4)return;
            for(var q:ore){
                for(var b:BlockPos.betweenClosed(q.offset(-5,-2,-5),q.offset(5,4,0))){
                    if(ore.contains(b))continue;
                    var block=b.getZ()==q.getZ()||b.getY()<q.getY()-1||b.getY()==q.getY()+4?DEEPSLATE:AIR;
                    w.setBlock(b,block.defaultBlockState(),2);
                }
                for(int dx:new int[]{-3,3}){
                    for(int h=-1;h<=3;h++)w.setBlock(q.offset(dx,h,-1),SPRUCE_LOG.defaultBlockState(),2);
                    w.setBlock(q.offset(dx,0,-2),LANTERN.defaultBlockState(),2);
                    w.setBlock(q.offset(dx,2,-2),LIGHT.defaultBlockState(),2);
                }
            }
            for(int x=-12;x<=16;x++)for(int z=-13;z<=10;z++){
                for(int h=0;h<12;h++)w.setBlock(new BlockPos(x,104+h,z),AIR.defaultBlockState(),2);
                var b=Math.abs(x)==12||Math.abs(z)==10?CHISELED_STONE_BRICKS:POLISHED_ANDESITE;
                w.setBlock(new BlockPos(x,103,z),b.defaultBlockState(),2);
            }
            for(int x=-5;x<=5;x++){
                for(int h=0;h<5;h++)
                    w.setBlock(new BlockPos(x,104+h,5),((x%4==0)?POLISHED_BASALT:h<2?DEEPSLATE_TILES:IRON_BARS).defaultBlockState(),2);
                w.setBlock(new BlockPos(x,109,5),CHISELED_STONE_BRICKS.defaultBlockState(),2);
            }
            for(int x:new int[]{-3,3}){
                w.setBlock(new BlockPos(x,104,4),BARREL.defaultBlockState(),2);
                w.setBlock(new BlockPos(x,105,4),LANTERN.defaultBlockState(),2);
            }
            w.setBlock(new BlockPos(0,104,3),CRAFTING_TABLE.defaultBlockState(),2);
            w.setBlock(new BlockPos(1,104,3),SMITHING_TABLE.defaultBlockState(),2);
            w.setBlock(new BlockPos(2,104,3),ANVIL.defaultBlockState(),2);
            p.setGameMode(GameType.SURVIVAL);
            var inv=p.getInventory();
            inv.clearContent();
            inv.setItem(0,new ItemStack(Items.DIAMOND_PICKAXE));
            for(String recipe:List.of("centrifuge","crystal","warhead","engine","frame","guidance","guidance","pad"))
                Workshop.recipes.get(recipe).forEach((key,count)->{
                    if(key instanceof net.minecraft.world.item.Item item)inv.add(new ItemStack(item,count));
                });
            var q=ore.getFirst();
            view(p,q.getX()+.5,q.getY()-1,q.getZ()-3,0,3);
            reel=0;
            System.out.println("WORKSHOP READY");
        }
        if(!Files.exists(Path.of("start.now")))return;
        int t=++reel;
        if(t==1)System.out.println("FILM START "+w.getGameTime());
        if(t<=240){
            var q=ore.get((t-1)/60);
            int u=(t-1)%60;
            if(u==0)view(p,q.getX()+.5,q.getY()-1,q.getZ()-2.5,0,2.3);
            if(u>=21&&u<46){
                if(u%5==1)p.swing(net.minecraft.world.InteractionHand.MAIN_HAND,net.minecraft.world.item.component.SwingAnimation.DEFAULT,true);
                w.destroyBlockProgress(p.getId()+500,q,(u-21)*10/25);
            }
            if(u==46){
                w.destroyBlockProgress(p.getId()+500,q,-1);
                if(!p.gameMode.destroyBlock(q))throw new IllegalStateException("Mine "+q);
                System.out.println("FILM ORE "+q);
            }
        }
        switch(t){
            case 245 -> hold(p,"uranium");
            case 290 -> view(p,.5,104,1,0,23);
            case 345 -> step(p,"craft centrifuge","centrifuge");
            case 400 -> view(p,-.5,104,.5,0,20);
            case 430 -> step(p,"deploy centrifuge",null);
            case 480 -> step(p,"craft u235",null);
            case 1690 -> step(p,"craft u235","crystal");
            case 1750 -> view(p,1.7,104,1,23,23);
            case 1760 -> step(p,"craft warhead 1","warhead");
            case 1830 -> step(p,"craft frame","frame");
            case 1900 -> step(p,"craft engine","engine");
            case 1970 -> step(p,"craft guidance","guidance");
            case 2040 -> step(p,"craft rocket","rocket");
            case 2110 -> step(p,"craft missile","missile");
            case 2180 -> step(p,"craft guidance","guidance");
            case 2250 -> step(p,"craft pad","pad");
            case 2310 -> view(p,7.5,104,-1.5,180,22);
            case 2360 -> {
                var center=p.blockPosition().relative(p.getDirection(),3);
                for(var q:BlockPos.betweenClosed(center.offset(-1,0,-1),center.offset(1,0,1)))
                    if(!q.equals(center))w.setBlockAndUpdate(q,POLISHED_BLACKSTONE.defaultBlockState());
                step(p,"deploy pad",null);
            }
            case 2400 -> {
                hold(p,"missile");
                var hub=near(p,LODESTONE);
                var pc=hub.east(2);
                w.setBlockAndUpdate(pc,REDSTONE_BLOCK.defaultBlockState());
                state.computers.add(pc.asLong());
                var mount=Launcher.at(w,hub);
                mount.setItem(0,p.getMainHandItem().split(1));
                mount.commit();
            }
            case 2460 -> step(p,"launch missile 7 80 -405",null);
            case 2461 -> p.setGameMode(GameType.SPECTATOR);
            case 2610 -> System.out.println("FILM END");
        }
        if(t>=500&&t<=1680){
            double a=(t-500)/1180.0*.92-.46;
            view(p,-.5+2.6*Math.sin(a),104,3.5-2.6*Math.cos(a),Math.toDegrees(a),23);
        }
        if(t>2460&&t<2610&&!state.flights.isEmpty()){
            var f=state.flights.getFirst();
            double u=(double)(w.getGameTime()-f.launch())/f.duration();
            var v=Effects.path(f,f.targets().getFirst(),u);
            double d=Math.min(22,9+u*48);
            view(p,v.x+d,v.y+1.6-u*27,v.z+d*.68,124,Math.toDegrees(Math.atan2(5-u*27,d*1.21)));
        }
    }
    boolean ridgeReady;
    void ridge(ServerLevel w,ServerPlayer p){
        if(!ridgeReady){
            for(int x=-75;x<=75;x++)for(int z=194;z<=258;z++){
                int height=151-Math.abs(z-226)*2-x*x/95;
                for(int y=58;y<=height;y++)w.setBlock(new BlockPos(x,y,z),STONE.defaultBlockState(),2);
            }
            ridgeReady=true;
            System.out.println("RIDGE ready");
        }
        if(state.zones.isEmpty())return;
        long age=w.getGameTime()-state.zones.getFirst().born();
        double u=Math.clamp((age-120)/560.,0.,1.);
        u=u*u*(3-2*u);
        if(age>=120&&age<=680)view(p,.5,108+97*u,.5+172*u,0,-3+36*u);
        if(age%40==0)System.out.println("RIDGE age="+age+" z="+p.getZ()+" y="+p.getY());
    }
    // A disposable observation shelter. Only the field is staged. The client
    // holds Use for each drink and Survival applies normal dose and damage.
    private static final double[] RATES={0,.1,1,10,50,150,300,0};
    private boolean compareMeter;
    // Survival observation deck. Leave the detector, HUD, sound and dose to the real mod.
    void dust(ServerLevel w,ServerPlayer p){
        if(reel<0){
            for(int x=-10;x<=10;x++)for(int z=-6;z<=12;z++){
                var q=new BlockPos(x,119,z);
                boolean edge=Math.abs(x)==10||z==12;
                w.setBlock(q,(edge?POLISHED_ANDESITE:(x%5==0||z%5==0)?POLISHED_DEEPSLATE:DEEPSLATE_TILES).defaultBlockState(),2);
                if(edge){
                    boolean post=x%6==0&&z==12;
                    w.setBlock(q.above(),(post?STONE_BRICKS:IRON_BARS).defaultBlockState(),3);
                    if(post)w.setBlock(q.above(2),SOUL_LANTERN.defaultBlockState(),3);
                }
            }
            view(p,.5,120,.5,0,13);
            p.setGameMode(GameType.SURVIVAL);
            p.getInventory().clearContent();
            p.setItemSlot(EquipmentSlot.OFFHAND,Workshop.make("counter"));
            reel=0;
            System.out.println("CLINIC ready");
        }
        if(!Files.exists(Path.of("start.now")))return;
        int age=reel++;
        long now=w.getGameTime();
        if(age==0){
            state.zones.clear();
            state.zones.add(new Zone(new Point(-400,120,0),now-262,3));
            System.out.println("DUST distance=400 radius="+state.zones.getFirst().radius());
        }
        // Accelerate deposition only. Sample real local density at each exposed column.
        if(age>=230&&age<390){
            for(int i=0;i<3;i++){
                int slot=((age-230)*3+i)*113%399;
                int x=slot%21-10,z=slot/21-6;
                AshLayers.settle(w,x,z);
            }
        }
        // Skip the quiet middle of the storm, aging the deposits by the same interval.
        if(age==400){
            var zone=state.zones.getFirst();
            state.zones.clear();
            state.zones.add(new Zone(zone.at(),zone.born()-17630,3));
            state.ashActivity.replaceAll((key,value)->value-(17630L<<6));
        }
        if(age>=620&&age<760&&age%3==0){
            int row=(age-620)/6-8;
            for(int x=-9;x<=9;x++){
                var q=new BlockPos(x,120,row);
                if(AshLayers.contains(w,q))w.destroyBlock(q,false);
            }
        }
        if(age%20==0){
            int flakes=Effects.ashCount(p.position(),now);
            System.out.println("DUST "+age+" field="+Effects.field(p.position(),now)
                +" air="+AshLayers.airborne(w,p.position(),flakes)+" ground="+AshLayers.deposits(w,p.position(),now)
                +" dose="+state.dose.getOrDefault(p.getUUID(),0.)+" game="+now);
        }
        if(age==900)System.out.println("CLINIC end meter");
    }
    void clinic(ServerLevel w,ServerPlayer p){
        if(Files.exists(Path.of("dust.now"))){dust(w,p);return;}
        if(reel<0){
            for(int x=-6;x<=6;x++)for(int z=-4;z<=8;z++){
                var q=new BlockPos(x,119,z);
                w.setBlock(q,(Math.abs(x)==6||z==8?POLISHED_ANDESITE:DEEPSLATE_TILES).defaultBlockState(),2);
                if(Math.abs(x)==6||z==8)w.setBlock(q.above(),IRON_BARS.defaultBlockState(),3);
                if(Math.abs(x)==5&&z<=6){
                    for(int y=1;y<=5;y++)w.setBlock(q.above(y),(z%3==0?STRIPPED_SPRUCE_LOG:TINTED_GLASS).defaultBlockState(),2);
                }
                if(z<=6)w.setBlock(q.above(6),SPRUCE_PLANKS.defaultBlockState(),2);
            }
            for(int side:new int[]{-1,1}){
                for(int i=1;i<=5;i++)w.setBlock(new BlockPos(side*4,119+i,6),POLISHED_DEEPSLATE.defaultBlockState(),2);
                for(int i=2;i<=4;i++)w.setBlock(new BlockPos(side*i,120,5),(i==2?BARREL:i==3?CRAFTING_TABLE:BLAST_FURNACE).defaultBlockState(),3);
                w.setBlock(new BlockPos(side*2,121,5),LANTERN.defaultBlockState(),3);
                w.setBlock(new BlockPos(side*3,121,5),(side<0?BREWING_STAND:FLOWER_POT).defaultBlockState(),3);
            }
            compareMeter=Files.exists(Path.of("meter.now"));
            if(compareMeter)w.setBlock(new BlockPos(0,120,0),STONE_SLAB.defaultBlockState(),3);
            view(p,.5,compareMeter?120.5:120,.5,0,7);
            p.setGameMode(GameType.SURVIVAL);
            p.getInventory().clearContent();
            p.setItemSlot(EquipmentSlot.OFFHAND,Workshop.make("counter"));
            if(!compareMeter)p.getInventory().setItem(1,Workshop.make("antirad").copyWithCount(3));
            reel=0;
            System.out.println("CLINIC ready");
        }
        if(!Files.exists(Path.of("start.now")))return;
        int age=reel++;
        if(compareMeter){
            // Keep the field constant between samples. The slab puts the
            // observer precisely at the centre of the test zone.
            int index=Math.min(RATES.length-1,age/140);
            double rate=RATES[index];
            state.zones.clear();
            if(rate>0){
                long decay=Math.round(Charge.of(3).halfLife()*Math.log(360/rate)/Math.log(2));
                state.zones.add(new Zone(new Point(p.blockPosition()),w.getGameTime()+1-decay,3));
            }
            if(age%140==0)System.out.println("METER "+age+" target="+rate);
            if(age==140*RATES.length+10)System.out.println("CLINIC end meter");
            return;
        }
        // A temporary absorption buffer keeps the observer alive long enough
        // to demonstrate all five symptom stages before the first drink.
        if(age==740)p.addEffect(new net.minecraft.world.effect.MobEffectInstance(
            net.minecraft.world.effect.MobEffects.ABSORPTION,800,3));
        if(age==80)state.zones.add(new Zone(new Point(p.blockPosition()),w.getGameTime()-1600,3));
        if(age==1520){state.zones.clear();hold(p,"antirad");}
        var dose=state.dose.getOrDefault(p.getUUID(),0.);
        if(age%20==0)System.out.println("CLINIC "+age+" dose="+dose+" max="+p.getMaxHealth()+" health="+p.getHealth());
        if(age==2070)System.out.println("CLINIC end dose="+dose+" max="+p.getMaxHealth()+" bottles="+p.getInventory().countItem(Items.GLASS_BOTTLE));
    }
    Scour testSweep;
    int take,frame;
    void buildings(ServerLevel w){
        if(Files.exists(Path.of("reset"+take))){
            // Restore the full area visited by the previous nearby sweep.
            for(int x=-96;x<=96;x++)for(int z=-96;z<=48;z++){
                for(int y=57;y<=71;y++){
                    var b=y<64?DIRT:y==64?GRASS_BLOCK:AIR;
                    if(y==64&&(Math.abs(x)%12==6||z==7||z==-7))b=GRAVEL;
                    var pos=new BlockPos(x,y,z);
                    if(!w.getBlockState(pos).is(b))w.setBlock(pos,b.defaultBlockState(),2);
                }
            }
            for(int i=0;i<3;i++){
                var wall=List.of(OAK_PLANKS,STONE_BRICKS,IRON_BLOCK).get(i);
                for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)for(int y=1;y<=6;y++){
                    int r=Math.max(Math.abs(x),Math.abs(z));
                    var b=AIR;
                    if(y==6)b=wall;
                    else if(r==3){
                        b=wall;
                        if(y==2||y==3){
                            if(Math.abs(z)==3&&Math.abs(x)==2||Math.abs(x)==3&&Math.abs(z)<2)b=GLASS;
                        }
                        if(z==3&&x==0&&y<4)b=AIR;
                    }
                    if(b!=AIR)w.setBlock(new BlockPos(12-i*12+x,64+y,z),b.defaultBlockState(),2);
                }
            }
            System.out.println("BUILT "+take);
            take++;
            frame=0;
            testSweep=null;
        }
        if(take==0||!Files.exists(Path.of("wave"+take)))return;
        int distance=take==3?40:80;
        var at=new Point(0,70,-distance);
        if(frame==0){
            if(take==4)new Blast(at,60).strike(w);
            else testSweep=Scour.terrain(at,Charge.of(60),w.getGameTime());
        }
        // Rehearse just the surface front at 1/12 speed for the close-ups.
        if(testSweep!=null&&frame<240)testSweep.nearby(w,distance-18+frame/6.,System.nanoTime()+16000000L);
        if(frame%20==0&&frame<=300){
            var counts=new ArrayList<Integer>();
            for(int x:new int[]{12,0,-12}){
                int n=0;
                for(var q:BlockPos.betweenClosed(x-4,65,-4,x+4,70,4))
                    if(!w.getBlockState(q).isAir()&&!w.getBlockState(q).is(FIRE))n++;
                counts.add(n);
            }
            System.out.println("WALLS "+take+" "+frame+" "+counts);
        }
        frame++;
    }
    Model parked;
    long ashStart;
    void ashTest(ServerLevel w){
        if(!Files.exists(Path.of("start.now")))return;
        var source=new Point(-128,65,0);
        int start=210;
        if(frame==0){
            for(int x=-3;x<=3;x++)
                w.setBlock(new BlockPos(x,65,3),SNOW.defaultBlockState().setValue(
                    net.minecraft.world.level.block.SnowLayerBlock.LAYERS,3),2);
        }
        // Accelerate only the weather clock. Keep real terrain, packet and rendering paths.
        if(frame==70){
            ashStart=w.getGameTime();
            state.zones.clear();
            state.zones.add(new Zone(source,ashStart-start,3));
        }
        if(frame>=70&&frame<=370){
            long now=ashStart+(frame-70)*60L;
            for(int n=1;n<=60;n++)AshLayers.tick(w,now+n);
        }
        if(frame==371)state.zones.clear();
        if(frame%50==0)System.out.println("DEPOSIT "+frame+" "+state.ash.values().stream().flatMap(m->m.values().stream()).mapToInt(Integer::bitCount).sum());
        frame++;
    }
    Point testSite;
    int airMode;
    void burial(ServerLevel w){
        if(testSite==null){
            int mode;
            try{mode=Integer.parseInt(Files.readString(Path.of("burial.now")).trim());}
            catch(Exception ex){return;}
            int cx=0,cz=365,best=Integer.MIN_VALUE;
            for(int x=-96;x<=96;x+=8)for(int z=269;z<=461;z+=8){
                int top=Burial.surface(w,x,z);
                if(top<67||!w.getBlockState(new BlockPos(x,top-1,z)).is(GRASS_BLOCK))continue;
                int score=0;
                for(int a=-16;a<=16;a+=4)for(int b=-16;b<=16;b+=4){
                    int h=Burial.surface(w,x+a,z+b);
                    score-=Math.abs(h-top)+(h<65?30:0);
                }
                if(score>best){best=score;cx=x;cz=z;}
            }
            int ground=Burial.surface(w,cx,cz);
            if(mode>3){
                airMode=mode-3;
                cx=0;cz=365;
                var preset=List.of("low","high","extreme").get(airMode-1);
                int offset=Airburst.offset(preset,Charge.of(64));
                ground=Airburst.surface(w,new Point(cx,ground,cz));
                testSite=new Point(cx,ground+offset,cz);
                System.out.println("BURIAL site "+testSite.y()+" ground="+ground+" x="+cx+" z="+cz);
                return;
            }
            int y=ground-(mode==1?48:mode==2?36:8);
            testSite=new Point(cx,y,cz);
            // Same observation gallery in each run, with a single bent vent in the second.
            for(int z=-28;z<=6;z++)for(int x=-5;x<=5;x++)for(int h=-3;h<=4;h++){
                var q=testSite.pos().offset(x,h,z);
                boolean wall=Math.abs(x)>=4||z==-28||z==6||h==-3||h==4;
                var block=wall?STONE:Math.abs(x)==3&&z%6==0?OAK_LOG:h==3&&z%6==0?OAK_PLANKS:AIR;
                if(h==-3&&x==0&&z%5==0)block=GLOWSTONE;
                if(h==-2&&Math.abs(x)==2)block=STONE_BRICKS;
                w.setBlock(q,block.defaultBlockState(),2);
            }
            for(int h=4;h<ground-y;h++)w.setBlock(testSite.pos().above(h),STONE.defaultBlockState(),2);
            if(mode==2){
                for(int x=2;x<14;x++)for(int dy=-1;dy<=2;dy++)for(int z=-1;z<=1;z++)
                    w.setBlock(testSite.pos().offset(x,dy,z),AIR.defaultBlockState(),2);
                for(int h=0;h<ground-y+20;h++)for(int x=11;x<=13;x++)for(int z=-1;z<=1;z++)
                    w.setBlock(testSite.pos().offset(x,h,z),AIR.defaultBlockState(),2);
            }
            System.out.println("BURIAL site "+y+" ground="+ground+" x="+cx+" z="+cz);
        }
        if(!staged&&Files.exists(Path.of("fire.now"))){
            var offsets=airMode==0?null:List.of(testSite.y()-Airburst.surface(w,testSite));
            state.flights.add(new Flight(testSite,List.of(testSite),w.getGameTime(),200,List.of(64L),true,offsets));
            staged=true;
        }
        if(!state.zones.isEmpty()&&!hit){
            hit=true;
            var zone=state.zones.getFirst();
            System.out.println("BURIAL outcome "+(zone.air()!=null?zone.air().mode(zone.charge())+3:zone.burial()==null?0:zone.burial().mode())
                +" kg="+zone.crystals()+" outlet="+zone.plume()+" tick="+zone.born());
        }
        if(hit&&!finished&&state.blasts.isEmpty()){
            finished=true;
            System.out.println("BURIAL cleared "+w.getGameTime());
        }
    }
    // The client moves these stacks from its inventory via ordinary clicks.
    int recipePage;
    boolean waitingForCraft;
    void recipes(ServerPlayer player){
        var entries=new ArrayList<>(Workshop.recipes.entrySet());
        entries.removeIf(e->e.getKey().equals("crystal"));
        if(recipePage>=entries.size()||!Files.exists(Path.of("recipe-"+recipePage)))return;
        var recipe=entries.get(recipePage);
        var key=recipe.getKey();
        if(waitingForCraft){
            var menu=(net.minecraft.world.inventory.CraftingMenu)player.containerMenu;
            if(key.equals("counter")){
                if(!Workshop.has(player,key))return;
            }else if(!Workshop.id(menu.getSlot(19).getItem()).equals(key))return;
            if(menu.getInputGridSlots().stream().anyMatch(slot->slot.hasItem())||!menu.getCarried().isEmpty())
                throw new AssertionError("Unspent ingredients "+key);
            System.out.println("RECIPE "+key+" "+recipe.getValue());
            recipePage++;
            waitingForCraft=false;
            return;
        }
        var w=player.level();
        if(recipePage==0){
            player.setGameMode(GameType.SURVIVAL);
            var bench=player.blockPosition().west();
            w.setBlockAndUpdate(bench,CRAFTING_TABLE.defaultBlockState());
            player.openMenu(w.getBlockState(bench).getMenuProvider(w,bench));
        }
        player.getInventory().clearContent();
        if(Files.exists(Path.of("preview.now"))){
            player.containerMenu.broadcastFullState();
            waitingForCraft=true;
            return;
        }
        var slots=Book.layout(key,recipe.getValue());
        for(int i=0;i<9;i++)player.getInventory().setItem(i+9,slots.get(i));
        player.containerMenu.broadcastFullState();
        waitingForCraft=true;
    }
    BlockPos console;
    int panelTick;
    void panel(ServerLevel w,ServerPlayer player){
        var inv=player.getInventory();
        if(console==null){
            player.setGameMode(GameType.SURVIVAL);
            console=player.blockPosition().north(3).above(7);
            for(var q:BlockPos.betweenClosed(console.offset(-6,-1,-6),console.offset(6,-1,6)))
                w.setBlockAndUpdate(q,SMOOTH_STONE.defaultBlockState());
            for(var q:BlockPos.betweenClosed(console.offset(-1,0,-1),console.offset(1,0,1)))
                w.setBlockAndUpdate(q,q.equals(console)?AIR.defaultBlockState():POLISHED_BLACKSTONE.defaultBlockState());
            var stand=console.south(3).above();
            w.setBlockAndUpdate(stand,SMOOTH_STONE.defaultBlockState());
            view(player,stand.getX()+.5,stand.getY()+1,stand.getZ()+.5,180,45);
            inv.clearContent();
            inv.setSelectedItem(Workshop.make("pad"));
        }
        panelTick++;
        var terminal=console.east(2);
        if(panelTick==65||panelTick==110||panelTick==130||panelTick==235){
            if(panelTick==110)inv.setSelectedItem(Workshop.make("computer"));
            if(panelTick==130){
                var item=Workshop.make(Files.exists(Path.of("mirv.now"))?"mirv":"icbm");
                if(Workshop.id(item).equals("mirv"))Workshop.stamp(item,List.of(3L,4L,5L));
                inv.setSelectedItem(item);
            }
            var q=switch(panelTick){
                case 65->console.below();
                case 110->terminal.below();
                case 130->console;
                default->terminal;
            };
            var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(q),net.minecraft.core.Direction.UP,q,false);
            player.gameMode.useItemOn(player,w,player.getMainHandItem(),net.minecraft.world.InteractionHand.MAIN_HAND,hit);
            if(panelTick==235&&!LaunchPanel.sessions.containsKey(player))throw new AssertionError("No launch dialog");
        }else if(panelTick==190){
            if(!state.mounted.containsKey(console.asLong()))throw new AssertionError("Missing mounted missile");
            player.closeContainer();
            view(player,console.getX()+.5,console.getY()+2,console.getZ()+3.5,180,18);
        }else if(state.flights.size()==1&&spinStage==0){
            var expected=Files.exists(Path.of("mirv.now"))?List.of(3L,4L,5L):List.of(3L);
            if(!state.flights.getFirst().charges().equals(expected)||state.mounted.containsKey(console.asLong()))
                throw new AssertionError("Incorrect payload or pad still loaded");
            System.out.println("PANEL DONE");
            spinStage++;
        }
    }
    int spinStage;
    void spin(ServerLevel w,ServerPlayer player){
        if(spinStage==0){
            player.setGameMode(GameType.SURVIVAL);
            var pos=player.blockPosition().west();
            w.setBlockAndUpdate(pos,BLAST_FURNACE.defaultBlockState());
            state.machines.add(pos.asLong());
            var inv=player.getInventory();
            inv.clearContent();
            inv.setItem(9,Workshop.make("uranium").copyWithCount(4));
            inv.setItem(10,new ItemStack(Items.AMETHYST_SHARD,8));
            inv.setItem(11,new ItemStack(Items.BLAZE_POWDER,4));
            var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos),net.minecraft.core.Direction.UP,pos,false);
            player.gameMode.useItemOn(player,w,player.getMainHandItem(),net.minecraft.world.InteractionHand.MAIN_HAND,hit);
            spinStage++;
        }else if(spinStage==1&&Workshop.has(player,"crystal")){
            if(player.containerMenu.getSlot(Centrifuge.OUTPUT).hasItem())throw new AssertionError("Output still present");
            System.out.println("SPIN DONE");
            spinStage++;
        }
    }
    public void onTick(MinecraftServer s){
        var w=s.overworld();
        if(w.players().isEmpty()||state==null)return;
        if(Files.exists(Path.of("panel.now"))){panel(w,w.players().getFirst());return;}
        if(Files.exists(Path.of("spin.now"))){spin(w,w.players().getFirst());return;}
        if(Files.exists(Path.of("recipe-0"))){recipes(w.players().getFirst());return;}
        if(Files.exists(Path.of("burial.now"))){burial(w);return;}
        if(Files.exists(Path.of("liftoff.now"))){
            var pad=new Point(0,65,0);
            if(frame==0){
                parked=new Model(w);
                parked.show(w,pad.center().add(0,3.4,0),new net.minecraft.world.phys.Vec3(0,1,0),true);
            }
            if(frame==30){
                parked.viewers.forEach(parked::remove);
                state.flights.add(new Flight(pad,List.of(new Point(360,65,0)),w.getGameTime(),360));
                Effects.ignite(w,pad.pos());
            }
            if(frame>=51&&frame<=235){
                var f=state.flights.getFirst();
                var at=Effects.path(f,f.targets().getFirst(),(frame-30)/360.);
                double zoom=Math.min(1,(frame-51)/120.);
                view(w.players().getFirst(),at.x-1,at.y-5,at.z+15+zoom*19,180,0);
            }
            if(frame==235)System.out.println("COAST");
            if(frame==260){
                state.flights.forEach(Model::finish);
                state.flights.clear();
            }
            frame++;
            return;
        }
        if(Files.exists(Path.of("ash_scene.now"))){ashTest(w);return;}
        if(Files.exists(Path.of("structures.now"))){buildings(w);return;}
        if(Files.exists(Path.of("sickness.now"))){clinic(w,w.players().getFirst());return;}
        if(Files.exists(Path.of("ridge.now")))ridge(w,w.players().getFirst());
        if(Files.exists(Path.of("workshop.now"))){workshop(w,w.players().getFirst());return;}
        if(Files.exists(Path.of("catalog.now")))catalog(w);
        if(!staged&&Files.exists(Path.of("gallery.now"))){
            int set=0;
            for(var e:w.getAllEntities())if(e instanceof Display.ItemDisplay item){
                var id=e.getX()>0?"uranium":"crystal";
                if(item.getSlot(0).set(Workshop.make(id)))set++;
            }
            if(set==2){cave(w);System.out.println("GALLERY ready");staged=true;}
        }
        if(!staged&&Files.exists(Path.of("mobs.now")))animals(w);
        // Arm a stationary test flight without teleporting the observer
        // and evicting the terrain that the shot has just warmed up.
        if(!hit&&state.flights.isEmpty()&&state.zones.isEmpty()&&Files.exists(Path.of("scale.now"))){
            var cue=Path.of("remote.now");
            if(Files.exists(cue))try{
                long kg=Long.parseLong(Files.readString(cue).trim());
                Files.delete(cue);
                var site=new Point(0,90,365);
                state.flights.add(new Flight(site,List.of(site),w.getGameTime(),200,List.of(kg)));
                System.out.println("SCALE payload "+kg);
            }catch(java.io.IOException e){throw new IllegalStateException(e);}
        }
        if(!state.zones.isEmpty())hit=true;
        if(hit&&state.zones.getFirst().at().x()==-191){
            long age=w.getGameTime()-state.zones.getFirst().born();
            if(age==96&&Files.exists(Path.of("census.now")))census(w);
            if(staged&&offset==112&&age==350){
                var zone=state.zones.getFirst();
                var c=zone.at().center();
                int inside=0,outside=0;
                for(int t=0;t<=6600;t++){
                    inside=Math.max(inside,Effects.ashCount(c.add(6063,0,0),zone.born()+t));
                    outside=Math.max(outside,Effects.ashCount(c.add(6081,0,0),zone.born()+t));
                }
                System.out.println("PLUME inner="+inside+" outer="+outside);
            }
            if(staged&&age>=192+offset/2&&age<=221+offset/2){
                for(int i=0;i<herd.size();i++){
                    var m=herd.get(i);
                    if(age==194+offset/2){m.setNoAi(false);m.setNoGravity(false);}
                    System.out.printf(Locale.ROOT,"MOB %d age=%d hp=%.3f x=%.3f y=%.3f z=%.3f vx=%.3f%n",
                        i,age,m.getHealth(),m.getX(),m.getY(),m.getZ(),m.getDeltaMovement().x);
                }
            }
            if(age==0||age>=175&&age<=225||age==300){
                int l=0,b=0;
                for(var q:BlockPos.betweenClosed(182,65,355,211,91,387)){
                    var block=w.getBlockState(q);
                    if(block.is(net.minecraft.tags.BlockTags.LOGS))l++;
                    if(block.is(net.minecraft.tags.BlockTags.LEAVES))b++;
                }
                if(l!=logs||b!=leaves)System.out.println("FOREST age="+age+" logs="+l+" leaves="+b);
                logs=l;leaves=b;
            }
        }
        if(hit&&Files.exists(Path.of("scale.now"))){
            var zone=state.zones.getFirst();
            if(!scaleReported){
                var charge=zone.charge();
                System.out.println("SCALE start "+zone.born()+" radius="+charge.devastation()+" edge="+charge.fringe()+" compact="+charge.compact);
                scaleReported=true;
            }
            // Keep upcoming chunks available during the disposable city survey.
            // The regular game still decides the order and performs all edits.
            if(zone.charge().devastation()>1000&&w.getGameTime()%16==0){
                var source=w.getChunkSource();
                if(!state.scars.isEmpty()){
                    var job=state.scars.getFirst();
                    var order=job.order();
                    for(int i=job.chunk;i<Math.min(job.chunk+160,order.size());i++)
                        source.addTicketWithRadius(Effects.LOAD,order.get(i),0);
                }else if(!state.deferred.isEmpty()){
                    int n=0;
                    for(long key:state.deferred.keySet()){
                        source.addTicketWithRadius(Effects.LOAD,net.minecraft.world.level.ChunkPos.unpack(key),0);
                        if(++n>=48)break;
                    }
                }
            }
            if(state.scars.isEmpty()&&state.blasts.isEmpty()&&state.waves.isEmpty()&&state.deferred.isEmpty()&&DistantTerrain.pending.isEmpty()){
                if(orbit==0){
                    System.out.println("SCALE refresh "+DistantTerrain.sent);
                    System.out.println("SCALE complete "+w.getGameTime());
                    orbit=-1;
                }
            }else if(w.getGameTime()%200==0)System.out.println("SCALE waiting "+state.deferred.size());
            if(orbit==-1&&Files.exists(Path.of("orbit.now")))orbit=1;
            if(orbit>0&&orbit<=240){
                double u=(orbit++-1)/239.,a=-.48+u*.96;
                double size=Math.max(54,zone.charge().devastation());
                double r=size*(1.05-.59*u),dy=size*(1.32-.88*u);
                w.players().getFirst().teleportTo(w,r*Math.sin(a),74+dy,365-r*Math.cos(a),Set.of(),(float)Math.toDegrees(a),(float)Math.toDegrees(Math.atan2(dy,r)),true);
            }
            if(w.getGameTime()%100==0&&!state.scars.isEmpty()){
                var job=state.scars.getFirst();
                System.out.println("SCALE progress "+job.chunk+"/"+job.order().size());
            }
            return;
        }
        if(hit&&!finished&&state.scars.isEmpty()&&state.blasts.isEmpty()){
            finished=true;
            System.out.println("SURVEY sweep finished "+w.getGameTime());
        }
        if(w.getGameTime()%100==0&&!state.scars.isEmpty()){
            var job=state.scars.getFirst();
            System.out.println("SURVEY progress "+job.chunk+"/"+job.order().size()
                +" age="+(w.getGameTime()-job.born)+" radius="+job.completedRadius());
        }
        if(orbit==0&&Files.exists(Path.of("fly.now")))orbit=1;
        if(orbit>0&&orbit<=400){
            double u=orbit++/400.,a=-.9+u*1.8,r=420-285*u,y=375-235*u;
            w.players().getFirst().teleportTo(w,r*Math.sin(a),y,365-r*Math.cos(a),Set.of(),(float)Math.toDegrees(a),(float)Math.toDegrees(Math.atan2(y-65,r)),true);
        }
        if(w.getGameTime()%10!=0)return;
        for(String tag:new String[]{"before","after"}){
            Path request=Path.of(tag+".now");
            if(!Files.exists(request))continue;
            try{
                Files.delete(request);
                int missing=0;
                try(var out=Files.newBufferedWriter(Path.of(tag+".csv"))){
                    for(int z=365-240;z<=365+240;z++)for(int x=-240;x<=240;x++){
                        if(w.getChunkSource().getChunkNow(x>>4,z>>4)==null){missing++;continue;}
                        int y=w.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1;
                        var q=new BlockPos(x,y,z);
                        var b=w.getBlockState(q);
                        out.write(x+","+z+","+y+","+w.getBiome(q).getRegisteredName()+","+b.getBlock()+","+!b.getFluidState().isEmpty());
                        out.newLine();
                    }
                }
                System.out.println("SURVEY "+tag+" missing "+missing);
            }catch(Exception e){throw new RuntimeException(e);}
        }
    }
}
