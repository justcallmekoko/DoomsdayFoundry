package ashfall;

import carpet.*;
import com.google.gson.Gson;
import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.api.ModInitializer;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.*;
import net.minecraft.resources.Identifier;
import com.mojang.serialization.Codec;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.dedicated.DedicatedServer;
import java.util.*;
import static net.minecraft.commands.Commands.*;
import static net.minecraft.world.level.block.Blocks.*;
import static ashfall.Workshop.*;

public final class Ashfall implements ModInitializer,CarpetExtension {
    record Point(int x,int y,int z){
        Point(BlockPos p){this(p.getX(),p.getY(),p.getZ());}
        BlockPos pos(){return new BlockPos(x,y,z);}
        Vec3 center(){return Vec3.atCenterOf(pos());}
        double range(Point b){return Math.hypot((double)x-b.x,(double)z-b.z);}
    }
    record Flight(Point start,List<Point> targets,long launch,int duration,List<Long> charges,boolean large,List<Integer> offsets){
        Flight(Point start,List<Point> targets,long launch,int duration,List<Long> charges,boolean large){
            this(start,targets,launch,duration,charges,large,null);
        }
        Flight(Point start,List<Point> targets,long launch,int duration,List<Long> charges){
            this(start,targets,launch,duration,charges,Charge.LARGE);
        }
        Charge charge(int i){return Charge.atLaunch(load(i),large);}
        long load(int i){return charges==null?3:charges.get(i);}
        Flight(Point start,List<Point> targets,long launch,int duration){this(start,targets,launch,duration,null);}
    }
    record Zone(Point at,long born,long crystals,double initial,boolean legacy,boolean large,Burial burial,Airburst air){
        Zone(Point at,long born,long crystals,double initial,boolean legacy,boolean large,Burial burial){
            this(at,born,crystals,initial,legacy,large,burial,null);
        }
        Zone(Point at,long born,long crystals,double initial,boolean legacy,boolean large){
            this(at,born,crystals,initial,legacy,large,null);
        }
        int radius(){
            if(air!=null)return air.fallout(charge());
            if(burial==null||burial.mode()==Burial.BREAK)return charge().fallout;
            return burial.mode()==Burial.SEALED?Math.min(burial.size()*3,burial.roof()-at.y()-1):burial.reach(charge());
        }
        Point plume(){return burial==null?at:burial.outlet();}
        int ashRange(Charge c){
            if(air!=null)return air.ash(c);
            return burial==null||burial.mode()==Burial.BREAK?c.ashReach():burial.mode()==Burial.VENT?radius()*3:0;
        }
        Zone(Point at,long born,long crystals,double initial,boolean legacy){
            this(at,born,crystals,initial,legacy,!legacy&&Charge.LARGE);
        }
        Zone(Point at,long born,long crystals){this(at,born,crystals,1,false);}
        Zone(Point at,long born){this(at,born,0);}
        Charge charge(){return Charge.atLaunch(crystals,large);}
        double peak(long now){
            double halves=Math.max(0.,(double)now-born)/Charge.of(crystals).halfLife();
            return Math.max(Double.MIN_VALUE,initial*Math.pow(.5,halves));
        }
        double dangerRadius(long now){
            return radius()*Math.max(0,1-Effects.TRACE/peak(now));
        }
        int duration(Charge c){return legacy?(int)Math.ceil(900*c.slow):c.ashDuration()/(air!=null&&air.mode(c)==2?4:1);}
    }
    static class State {
        Set<Long> deposits=new HashSet<>(),pads=new HashSet<>(),machines=new HashSet<>();
        Set<Long> computers=new HashSet<>();
        Map<Long,String> mounted=new HashMap<>();
        transient Map<Long,Launcher> mounts=new HashMap<>();
        Set<Long> silentSites=new HashSet<>();
        Map<Long,Long> lights=new HashMap<>(),batches=new HashMap<>();
        Map<Long,String> centrifugeSlots=new HashMap<>(),unreadableSlots=new HashMap<>();
        transient Map<Long,Centrifuge.Machine> centrifuges=new HashMap<>();
        List<Flight> flights=new ArrayList<>();
        Fallout zones=new Fallout();
        Map<Long,Map<Integer,Integer>> ash=new HashMap<>();
        // Per deposited layer, keep the game tick and six bits of plume density.
        Map<Long,Long> ashActivity=new HashMap<>();
        Map<Long,Long> ashThrough=new HashMap<>();
        transient LinkedHashSet<Long> ashWatch=new LinkedHashSet<>();
        Map<Long,long[]> waterActivity=new HashMap<>();
        Map<UUID,Wildlife.Dose> animalDose=new HashMap<>();
        Map<UUID,Double> dose=new HashMap<>();
        LinkedHashMap<Long,BlastDrops.Cache> debris=new LinkedHashMap<>();
        transient int debrisTurn;
        transient long nextCoverTicket;
        List<Scour> scars=new ArrayList<>();
        List<Shockwave> waves=new ArrayList<>();
        Map<Long,ArrayDeque<DeferredWave>> deferred=new HashMap<>();
        transient LinkedHashSet<Long> ready=new LinkedHashSet<>();
        List<Blast> blasts=new ArrayList<>();
    }
    static State state;
    static Store data;
    static class Store extends SavedData {
        State contents=new State();
        Store(){}
        Store(List<String> parts){contents=Objects.requireNonNull(gson.fromJson(String.join("",parts),State.class));}
        List<String> parts(){
            String json=gson.toJson(contents);
            List<String> out=new ArrayList<>();
            for(int i=0;i<json.length();i+=30000)out.add(json.substring(i,Math.min(i+30000,json.length())));
            return out;
        }
    }
    static final SavedDataType<Store> DATA=new SavedDataType<>(Identifier.parse("ashfall:world"),Store::new,
        Codec.STRING.listOf().xmap(Store::new,Store::parts),net.minecraft.util.datafix.DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    static final Gson gson=new Gson();
    static final Map<String,Integer> ranges=Map.of("missile",2048,"icbm",65536,"mirv",49152,"site",65536);
    public void onInitialize(){CarpetServer.manageExtension(this);}
    public void onServerLoadedWorlds(MinecraftServer server){
        DistantTerrain.start();
        data=server.overworld().getDataStorage().computeIfAbsent(DATA);
        state=data.contents;
        if(state.zones.migrate(server.overworld().getGameTime()))save();
        Wildlife.publish(state.zones);
        Sites.refresh(server.overworld());
        state.ready.addAll(state.deferred.keySet()); // Check chunks loaded before the save was attached.
        drain();
    }
    public static void chunkLoaded(ServerLevel w,long key){
        if(state!=null&&w.dimension()==Level.OVERWORLD&&state.deferred.containsKey(key))
            state.ready.add(key);
    }
    static void save(){if(data!=null)data.setDirty();}
    public static boolean severeSickness(ServerPlayer p){
        return state!=null&&!p.isCreative()&&!p.isSpectator()
            &&Sickness.stage(state.dose.getOrDefault(p.getUUID(),0.))>=4;
    }
    public static void consumeMedicine(ServerPlayer p,ItemStack stack){
        if(state==null||!id(stack).equals("antirad"))return;
        var key=p.getUUID();
        var dose=state.dose.get(key);
        if(dose==null)return;
        if(dose<=30)state.dose.remove(key);
        else state.dose.put(key,dose-30);
        Sickness.sync(p,state.dose.getOrDefault(key,0.));
        save();
    }
    public static void died(ServerPlayer p){
        Sickness.sync(p,0);
        if(state!=null&&state.dose.remove(p.getUUID())!=null)save();
    }
    public static void drain(){
        if(state==null)return;
        Long key;
        while((key=Sites.deposits.poll())!=null)if(state.deposits.add(key))save();
    }
    static boolean protectedAt(ServerLevel w,BlockPos pos,int margin){
        int radius=w.getServer() instanceof DedicatedServer d?d.spawnProtectionRadius():0;
        var spawn=w.getRespawnData().pos();
        return radius>0&&Math.abs(pos.getX()-spawn.getX())<=radius+margin&&Math.abs(pos.getZ()-spawn.getZ())<=radius+margin;
    }
    static boolean busy(int incoming){
        int pending=state.blasts.size()+state.scars.size()+state.waves.size()+3*incoming;
        for(var f:state.flights)pending+=3*f.targets().size();
        return state.flights.size()>=8||pending>72;
    }
    public void onServerClosed(MinecraftServer server){drain();Sites.refresh(server.overworld());}
    public static void closed(){LaunchPanel.sessions.clear();Shelter.clear();Wildlife.publish(null);RadiationBoundary.clear();OreViews.viewers.clear();OreViews.retiring.clear();Model.active.clear();state=null;data=null;Sites.deposits.clear();Sites.openSites.clear();}
    public void onTick(MinecraftServer server){
        if(state==null)return;
        var w=server.overworld();
        drain();
        long t=w.getGameTime();
        OreViews.flush(t);
        if(t%5==0){OreViews.tick(w);Launcher.render(w);}
        for(var p:server.getPlayerList().getPlayers())Book.sync(p,false);
        if(t%20==0)for(var player:server.getPlayerList().getPlayers())
            Workshop.update(player,server.isResourcePackRequired());
        boolean changed=state.flights.removeIf(f->Effects.fly(w,f,t));
        if(!state.waves.isEmpty()||!state.ready.isEmpty()||!state.blasts.isEmpty()||!state.scars.isEmpty()){
            BlastDrops.begin(!state.scars.isEmpty()&&state.scars.stream().anyMatch(job->job.radius>=512));
            try{changed|=damage(w,t);}
            finally{BlastDrops.flush(w);}
        }
        BlastDrops.release(w);
        Effects.exposure(w,t);
        AshLayers.tick(w,t);
        DistantTerrain.tick(w,t);
        if(t%20==0)for(var player:server.getPlayerList().getPlayers())
            if(player.level()!=w)Sickness.update(player,0,t);
        if(changed||!state.blasts.isEmpty()||!state.dose.isEmpty()||!state.lights.isEmpty())save();
    }
    private boolean damage(ServerLevel w,long t){
        boolean changed=false;
        if(!state.waves.isEmpty()){
            // The block work budget must never delay hits on moving entities.
            // Snapshot once, since a fatal hit may change the level's entity list.
            if(state.waves.stream().anyMatch(wave->wave.active(t-1)||wave.scan.born==t)){
                var targets=new ArrayList<LivingEntity>();
                w.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(LivingEntity.class),e->true,targets);
                for(var wave:state.waves)wave.affect(w,t,targets);
            }
            long deadline=System.nanoTime()+2500000L;
            int jobs=state.waves.size();
            while(jobs-->0&&System.nanoTime()<deadline){
                var wave=state.waves.removeFirst();
                if(!wave.step(w,t,deadline))state.waves.add(wave);
            }
            changed=true;
        }
        if(!state.ready.isEmpty())changed|=DeferredWave.tick(w,t);
        if(!state.blasts.isEmpty()&&state.blasts.getFirst().step(w)){
            state.blasts.removeFirst();
            changed=true;
        }
        if(t%20==0)for(var scan:state.scars)Effects.terrainProgress(w,scan,t);
        if(!state.scars.isEmpty()){
            var job=state.scars.removeFirst();
            if(!job.step(w))state.scars.add(job);
            changed=true;
        }
        return changed;
    }
    public static boolean mine(ServerLevel w,ServerPlayer p,BlockPos q){
        if(state==null||w.dimension()!=Level.OVERWORLD||!Sites.ore(w.getSeed(),q))return false;
        drain();
        if(!state.deposits.remove(q.asLong()))return false;
        OreViews.mined(w,q);
        give(p,"uranium");
        save();
        return true;
    }
    public static boolean irradiated(Level level,BlockPos q){
        return level instanceof ServerLevel w && w.dimension()==Level.OVERWORLD &&
            state!=null && AshLayers.local(w,Vec3.atCenterOf(q),w.getGameTime())>Effects.TRACE;
    }
    public static void taint(ServerLevel w,Entity e,net.minecraft.world.entity.item.ItemEntity drop){
        if(drop!=null&&state!=null&&w.dimension()==Level.OVERWORLD&&Effects.meat.contains(drop.getItem().getItem())
                &&(Shelter.hazard(w,e.position(),w.getGameTime())>0||Wildlife.tainted(e,w.getGameTime()))){
            drop.setItem(make("tainted").copyWithCount(drop.getItem().getCount()));
        }
    }
    public void registerCommands(CommandDispatcher<CommandSourceStack> d,CommandBuildContext ctx){
        for(String name:List.of("ash","df"))d.register(literal(name).executes(c->run(c.getSource().getPlayerOrException(),"help"))
            .then(argument("action",StringArgument.greedyString()).executes(c->
                run(c.getSource().getPlayerOrException(),StringArgument.getString(c,"action")))));
    }
    static int reply(ServerPlayer p,String text,boolean ok){
        p.sendSystemMessage(Component.literal((ok?"§6DoomsdayFoundry §8› §f":"§cDoomsdayFoundry › ")+text));
        return ok?1:0;
    }
    static BlockPos near(ServerPlayer p,Block b){
        var w=p.level();
        var a=p.blockPosition();
        BlockPos best=null;
        for(var q:BlockPos.betweenClosed(a.offset(-4,-3,-4),a.offset(4,3,4))){
            if((w.getBlockState(q).getBlock()==b||b==WATER&&AshLayers.source(w.getBlockState(q))) && w.mayInteract(p,q)
                &&(b!=BLAST_FURNACE||state.machines.contains(q.asLong()))
                &&(b!=LODESTONE||LaunchPanel.registered(w,q)&&Sites.pad(w,q))
                &&(best==null||q.distSqr(a)<best.distSqr(a)))best=q.immutable();
        }
        return best;
    }
    static int run(ServerPlayer p,String line){
        var w=p.level();
        if(state==null||w.dimension()!=Level.OVERWORLD||!p.mayBuild()||!p.isAlive())
            return reply(p,"Requires a living builder in the Overworld and active world data.",false);
        String[] a=line.trim().toLowerCase(Locale.ROOT).split("\\s+");
        String id=a.length>1?a[1]:"";
        if(id.equals("u235")||id.equals("u-235"))id="crystal";
        if(Set.of("launch","scan","status").contains(a[0])&&Pulse.jammed(p,w.getGameTime()))
            return reply(p,"Electronics offline. Try again shortly.",false);
        switch(a[0]){
            case "panel":return LaunchPanel.handle(p,a);
            case "heights":{
                try{
                    long kg=Long.parseLong(id);
                    if(kg>0&&a.length==2){
                        var charge=Charge.of(kg);
                        return reply(p,kg+" kg above surface • Low "+Airburst.offset("low",charge)
                            +" • High "+Airburst.offset("high",charge)+" • Extreme "+Airburst.offset("extreme",charge)+" blocks",true);
                    }
                }catch(NumberFormatException ignored){}
                return reply(p,"Use /df heights followed by whole kg.",false);
            }
            case "recipe":
                return Guide.recipe(p,id);
            case "purify":return Water.purify(p);
            case "craft":{
                if(!recipes.containsKey(id))return reply(p,"See /ash recipe",false);
                if(id.equals("crystal"))return refine(p);
                if(near(p,CRAFTING_TABLE)==null)return reply(p,"Stand by a crafting table.",false);
                var cost=new LinkedHashMap<>(recipes.get(id));
                var loads=new ArrayList<Long>();
                if(id.equals("warhead")){
                    int n=a.length==2?3:count(p,a[2]);
                    if(n<1||a.length>3)return reply(p,"Choose whole kilograms of U-235 or all.",false);
                    cost.put("crystal",n);
                    loads.add((long)n);
                }
                if(!spend(p,cost,loads))return reply(p,"Missing materials for "+id,false);
                var item=make(id);
                if(!loads.isEmpty())stamp(item,loads);
                give(p,item);
                return reply(p,"Built "+label(id)+(loads.isEmpty()?"":" • "+mass(loads)),true);
            }
            case "load":{
                var held=p.getMainHandItem();
                int n=count(p,id);
                if(a.length!=2||n<1||!Workshop.id(held).equals("warhead")||near(p,CRAFTING_TABLE)==null)
                    return reply(p,"Hold a warhead near a crafting table. /ash load <kg|all>",false);
                long current=amount(held,0);
                if(current>Long.MAX_VALUE-n||!pay(p,Map.of("crystal",n)))return reply(p,"Cannot add that much U-235.",false);
                var single=held.copyWithCount(1);
                stamp(single,List.of(current+n));
                if(held.getCount()==1)p.getInventory().setSelectedItem(single);
                else {held.shrink(1);give(p,single);}
                return reply(p,"Warhead • "+(current+n)+" kg U-235",true);
            }
            case "deploy":{
                boolean pad=id.equals("pad");
                if(!pad&&!id.equals("centrifuge")&&!id.equals("computer"))return reply(p,"Deploy pad, computer or centrifuge.",false);
                BlockPos center=p.blockPosition().relative(p.getDirection(),3);
                return deploy(p,id,center);
            }
            case "scan":
                if(id.equals("water")){
                    if(!has(p,"counter"))return reply(p,"Carry a counter.",false);
                    var water=near(p,WATER);
                    return reply(p,water==null?"No water nearby.":"Dose rate at water • "+Sickness.rate(Water.rate(w,water,w.getGameTime())+Effects.background(w.getGameTime())),water!=null);
                }
                return scan(p,id);
            case "salvage":case "launch":return launch(p,a);
            case "arm":{
                long load=amount(selected(p,"warhead"),0);
                if(a.length!=2||!id.equals("confirm")||protectedAt(w,p.blockPosition(),Charge.of(load).margin())
                    ||busy(1)||!w.mayInteract(p,p.blockPosition())||!pay(p,Map.of("warhead",1)))
                    return reply(p,"Requires a warhead, an unprotected site and /ash arm confirm",false);
                var q=new Point(p.blockPosition());
                state.flights.add(new Flight(q,List.of(q),w.getGameTime(),200,List.of(load)));
                save();
                return reply(p,"Warhead armed here. Ten seconds!",true);
            }
            case "status":return reply(p,(has(p,"counter")?Sickness.reading(p):"Carry a Geiger counter to check dose")+" • suit pieces "+Effects.suit(p)+"/4",true);
            default:return Guide.open(p);
        }
    }
    private static int deploy(ServerPlayer p,String id,BlockPos center){
        var w=p.level();
        boolean pad=id.equals("pad");
        int r=pad?1:0;
        for(var q:BlockPos.betweenClosed(center.offset(-r,0,-r),center.offset(r,0,r))){
            if(!w.isInWorldBounds(q)||!w.getWorldBorder().isWithinBounds(q)||!w.mayInteract(p,q)||w.getBlockState(q.below()).isAir())
                return reply(p,"Choose a supported site inside the build area.",false);
            if(q.equals(center)){
                if(!w.getBlockState(q).isAir()||!w.getEntitiesOfClass(LivingEntity.class,new net.minecraft.world.phys.AABB(q)).isEmpty())
                    return reply(p,"Clear the center first.",false);
            }else if(!w.getBlockState(q).is(POLISHED_BLACKSTONE))
                return reply(p,LaunchPanel.BUILD,false);
        }
        if(!has(p,id))return reply(p,"Craft the controller or kit first.",false);
        if(!w.setBlockAndUpdate(center,(pad?LODESTONE:id.equals("computer")?REDSTONE_BLOCK:BLAST_FURNACE).defaultBlockState()))
            return reply(p,"Could not install here.",false);
        if(!pay(p,Map.of(id,1))){
            w.setBlockAndUpdate(center,AIR.defaultBlockState());
            return reply(p,"Missing item.",false);
        }
        (pad?state.pads:id.equals("computer")?state.computers:state.machines).add(center.asLong());
        save();
        return reply(p,"Deployed "+label(id)+" at "+center.toShortString(),true);
    }
    public static boolean useWorkshop(ServerPlayer p,net.minecraft.world.phys.BlockHitResult hit,boolean place){
        var w=p.level();
        var q=hit.getBlockPos();
        if(state==null||w.dimension()!=Level.OVERWORLD||!p.mayBuild()||!p.isAlive()||p.isSpectator()
            ||!w.mayInteract(p,q)||!w.getWorldBorder().isWithinBounds(q))return false;
        if(!place){
            if(w.getBlockState(q).is(REDSTONE_BLOCK)&&state.computers.contains(q.asLong())){
                LaunchPanel.open(p,q);
                return true;
            }
            if(w.getBlockState(q).is(LODESTONE)&&LaunchPanel.registered(w,q)){
                Launcher.open(p,q);
                return true;
            }
            if(!w.getBlockState(q).is(BLAST_FURNACE)||!state.machines.contains(q.asLong()))return false;
            Centrifuge.open(p,q);
            return true;
        }
        String kit=Workshop.id(p.getMainHandItem());
        if((kit.equals("centrifuge")||kit.equals("pad")||kit.equals("computer"))&&hit.getDirection()==net.minecraft.core.Direction.UP
            &&!w.getBlockState(q).is(CRAFTING_TABLE)){
            var center=q.above();
            deploy(p,kit,center);
            return true;
        }
        return false;
    }
    static int refine(ServerPlayer p){
        var q=near(p,BLAST_FURNACE);
        if(q==null||!state.machines.contains(q.asLong()))return reply(p,"Stand beside a deployed centrifuge.",false);
        return refine(p,q);
    }
    private static int refine(ServerPlayer p,BlockPos q){
        long now=p.level().getGameTime(),key=q.asLong();
        var machine=Centrifuge.machine(p.level(),q);
        machine.advance();
        if(!machine.getItem(3).isEmpty()){
            machine.removeItemNoUpdate(3);
            machine.commit();
            give(p,"crystal");
            return reply(p,"Collected 1 kg of uranium-235.",true);
        }
        Long ready=state.batches.get(key);
        if(ready==null){
            if(!spend(p,recipes.get("crystal"),null,machine.reserved))return reply(p,describe("crystal"),false);
            state.batches.put(key,now+Centrifuge.DURATION);
            machine.persist();
            return reply(p,"Spinning. Repeat in 60 seconds to collect.",true);
        }
        return reply(p,"Spinning • "+((ready-now+19)/20)+" seconds left",false);
    }
    static int scan(ServerPlayer p,String id){
        drain();
        boolean site=id.equals("site");
        if(!has(p,site?"receiver":"counter"))return reply(p,"Carry a "+(site?"receiver":"counter"),false);
        var a=p.blockPosition();
        var best=nearestSignal(p.level(),a,site);
        if(best==null)return reply(p,"No local signal.",false);
        if(!site)return reply(p,"Uranium at "+best.toShortString(),true);
        if(best.distSqr(a)<96*96&&p.level().getChunkSource().getChunkNow(best.getX()>>4,best.getZ()>>4)!=null)
            return reply(p,"Silo signal at "+best.toShortString(),true);
        return reply(p,"Possible silo near "+(best.getX()>>5)*32+", "+(best.getZ()>>5)*32+" • rescan within 96 blocks",true);
    }
    static BlockPos nearestSignal(ServerLevel w,BlockPos a,boolean site){
        int s=site?512:16;
        BlockPos best=null;
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            int x=Math.floorDiv(a.getX(),s)+i,z=Math.floorDiv(a.getZ(),s)+j;
            var q=site?Sites.vault(w.getSeed(),x,z):Sites.vein(w.getSeed(),new net.minecraft.world.level.ChunkPos(x,z));
            if(q==null||!w.getWorldBorder().isWithinBounds(q))continue;
            var chunk=w.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4);
            if(site){
                // Never generate terrain for a scan. A loaded site supersedes the last observation.
                if(chunk!=null)Sites.observe(chunk,q);
                if(state.silentSites.contains(q.asLong()))continue;
            }else{
                if(chunk==null)continue;
                if(!state.deposits.contains(q.asLong())||w.getBlockState(q).getBlock()!=DEEPSLATE_EMERALD_ORE)q=q.east();
                if(w.getBlockState(q).getBlock()!=DEEPSLATE_EMERALD_ORE||!state.deposits.contains(q.asLong()))continue;
            }
            if(best==null||q.distSqr(a)<best.distSqr(a))best=q;
        }
        return best;
    }
    static int launch(ServerPlayer p,String[] a){
        if(a[0].equals("salvage"))return launch(p,a,near(p,LODESTONE),null,false);
        var computer=PadLink.nearest(p);
        if(computer==null)return reply(p,"Use a connected launch computer.",false);
        return launch(p,a,PadLink.find(p.level(),computer),computer,false);
    }
    static int launch(ServerPlayer p,String[] a,BlockPos q,BlockPos computer,boolean review){
        return launch(p,a,q,computer,review,null);
    }
    static String targetProblem(ServerPlayer p,BlockPos check,double distance,int range,int margin){
        var w=p.level();
        if(distance>range)return String.format(Locale.US,"%,d blocks from pad. Maximum %,d blocks.",(long)Math.ceil(distance),range);
        if(w.isOutsideBuildHeight(check))return "Y "+check.getY()+" is outside "+w.getMinY()+" to "+w.getMaxY()+".";
        if(!w.isInWorldBounds(check)||!w.getWorldBorder().isWithinBounds(check))return "Outside the world border.";
        if(protectedAt(w,check,margin)){
            var spawn=w.getRespawnData().pos();
            return "Damage zone overlaps protected spawn at X "+spawn.getX()+", Z "+spawn.getZ()+".";
        }
        if(!w.mayInteract(p,check))return "This area is protected.";
        return null;
    }
    static int launch(ServerPlayer p,String[] a,BlockPos q,BlockPos computer,boolean review,java.util.function.Consumer<String> problem){
        var w=p.level();
        if(q==null||!Sites.pad(w,q))return reply(p,"Check the pad frame and computer connection.",false);
        var origin=new Point(q);
        boolean vault=q.equals(Sites.vault(w.getSeed(),q.getX()>>9,q.getZ()>>9));
        if(!vault&&!state.pads.contains(q.asLong()))return reply(p,"Install a launch pad controller first.",false);
        boolean salvage=a[0].equals("salvage");
        String kind=salvage?"site":a.length>1?a[1]:"";
        var offsets=new ArrayList<Integer>();
        var loads=new ArrayList<Long>();
        if(!salvage&&!PadLink.valid(p,computer,q))return reply(p,"Launch computer disconnected.",false);
        var mount=Launcher.at(w,q);
        var item=mount.getItem(0);
        boolean found=kind.equals("site");
        if(found&&(!vault||!Sites.loaded(w,q)))return reply(p,"No intact site missile.",false);
        if(!found&&(item.isEmpty()||!kind.equals(Workshop.id(item))))return reply(p,"Load the matching missile on the pad first.",false);
        if(!found&&!mount.clear())return reply(p,"Clear the pad overhead.",false);
        if(!found&&Sites.loaded(w,q))return reply(p,"Launch or salvage the existing missile first.",false);
        List<Point> targets=new ArrayList<>();
        int range=ranges.getOrDefault(kind,0);
        double max=0;
        if(!salvage){
            if(range==0||a.length!=(kind.equals("mirv")?11:5)||busy(kind.equals("mirv")?3:1))
                return reply(p,"Use one X Y Z triple, or three for MIRV. Check the eight-flight limit and pending terrain jobs.",false);
            try{
                for(int i=2;i<a.length;i+=3){
                    long load=payload(kind,item,targets.size());
                    int agl=Airburst.offset(a[i+1],Charge.of(load));
                    offsets.add(agl);
                    Point b=new Point(Integer.parseInt(a[i]),agl<0?Integer.parseInt(a[i+1]):64+agl,Integer.parseInt(a[i+2]));
                    var check=b.pos().atY(agl<0?b.y():64);
                    loads.add(load);
                    double distance=origin.range(b);
                    max=Math.max(max,distance);
                    String reason=targetProblem(p,check,distance,range,Charge.of(load).margin());
                    if(reason!=null){
                        String message="Target "+(targets.size()+1)+" ("+b.x()+", "+b.z()+") • "+reason;
                        if(problem!=null)problem.accept(message);
                        return reply(p,message,false);
                    }
                    targets.add(b);
                }
            }catch(NumberFormatException e){return reply(p,"Use X Y Z. Y accepts an integer, agl:0 through agl:384, low, high or extreme.",false);}
        }
        if(found){
            for(int i=1;i<=4;i++)if(!w.mayInteract(p,q.above(i)))return reply(p,"Protected silo.",false);
        }
        if(review)return 1;
        if(found){
            for(int i=1;i<=4;i++)w.setBlockAndUpdate(q.above(i),AIR.defaultBlockState());
            state.silentSites.add(q.asLong());
        }else mount.take();
        if(salvage){
            for(String part:List.of("frame","engine","guidance","crystal"))give(p,part);
        }else{
            state.flights.add(new Flight(origin,targets,w.getGameTime(),300+(int)(max/6),loads,Charge.LARGE,offsets.stream().allMatch(h->h<0)?null:offsets));
            Effects.ignite(w,q);
        }
        save();
        return reply(p,salvage?"Recovered hardware and 1 kg of uranium-235.":"Launch confirmed • "+targets.size()+" target(s)",true);
    }
}
