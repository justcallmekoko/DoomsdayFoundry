package ashfall;
import carpet.*;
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
    boolean hit,finished;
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
            if(requested<3){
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
    public void onTick(MinecraftServer s){
        var w=s.overworld();
        if(w.players().isEmpty()||state==null)return;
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
        if(hit&&!finished&&state.scars.isEmpty()&&state.blasts.isEmpty()){
            finished=true;
            System.out.println("SURVEY sweep finished "+w.getGameTime());
        }
        if(w.getGameTime()%100==0&&!state.scars.isEmpty()){
            var job=state.scars.getFirst();
            System.out.println("SURVEY progress "+job.chunk+"/"+job.order().size());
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
