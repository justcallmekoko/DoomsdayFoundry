package ashfall;

import java.nio.file.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import static ashfall.Ashfall.*;

// Compiled only into the optional solo timing build. No names, locations or seeds on disk.
final class Timing {
    static final Path output=Path.of("solo.json");
    static final Map<String,Object> row=new TreeMap<>();
    static final Map<String,Long> milestones=new TreeMap<>();
    static final String profile=System.getProperty("df.profile","");
    static final String route=System.getProperty("df.route","");
    static long started,last,online,active,ticks,activity;
    static UUID participant;
    static int deaths,salvages;
    static boolean dead,ended;
    static double x,y,z;
    static float yaw,pitch;
    static void tick(MinecraftServer server){
        if(ended)return;
        var players=server.getPlayerList().getPlayers();
        long now=System.nanoTime();
        if(started!=0&&now-started>=345_600_000_000_000L){save("timeout");return;}
        if(players.isEmpty()){last=0;return;}
        var p=players.getFirst();
        if(participant==null){
            if(Files.exists(output)){
                // Never mix two server sessions. Keep the original record for review.
                System.out.println("Solo timer disabled. Existing solo.json is from another session.");
                ended=true;return;
            }
            if(!Set.of("new","experienced").contains(profile)
                ||!Set.of("missile","icbm","mirv").contains(route)){
                System.out.println("Solo timer disabled. Check profile, route and existing solo.json.");
                ended=true;return;
            }
            started=activity=now;
            participant=p.getUUID();
            row.put("profile",profile);
            row.put("route",route);
            row.put("difficulty",server.overworld().getDifficulty().name());
            row.put("milestones",milestones);
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Solo timing enabled. This server records progress and play times locally."));
            if(state==null||!state.pads.isEmpty()||!state.machines.isEmpty()||!state.silentSites.isEmpty()
                ||!state.flights.isEmpty()||!state.zones.isEmpty()){save("invalid_world");return;}
            if(!p.getInventory().isEmpty()){save("invalid_inventory");return;}
        }
        if(server.overworld().getDifficulty()!=net.minecraft.world.Difficulty.NORMAL||players.size()!=1||!participant.equals(p.getUUID())||p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL){
            save("invalid_session");return;
        }
        if(!p.isAlive()&&!dead)deaths++;
        dead=!p.isAlive();
        if(x!=p.getX()||y!=p.getY()||z!=p.getZ()||yaw!=p.getYRot()||pitch!=p.getXRot())activity=now;
        x=p.getX();y=p.getY();z=p.getZ();yaw=p.getYRot();pitch=p.getXRot();
        if(last!=0){
            online+=now-last;ticks++;
            if(now-activity<60_000_000_000L)active+=now-last;
        }
        last=now;
        if(ticks%200==0)save("running");
    }
    static void accepted(ServerPlayer p,String line){
        if(ended||!p.getUUID().equals(participant))return;
        if(System.nanoTime()-started>=345_600_000_000_000L){save("timeout");return;}
        if(p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL){save("invalid_session");return;}
        activity=System.nanoTime();
        var a=line.trim().toLowerCase(Locale.ROOT).split("\\s+");
        String verb=a[0],id=a.length>1?a[1]:"";
        if(verb.equals("salvage")){salvages++;mark("salvage");}
        else if(verb.equals("craft")&&id.equals("warhead")){
            mark("warhead");
            if(!row.containsKey("first_kg")){
                var held=Workshop.selected(p,"warhead");
                if(!held.isEmpty())row.put("first_kg",Workshop.amount(held,0));
            }
        }else if(verb.equals("deploy")&&id.equals("pad"))mark("pad");
        else if(verb.equals("launch")){
            var flight=state.flights.getLast();
            row.put("payload",flight.charges());
            row.put("targets",flight.targets().size());
            mark("launch");
            boolean built=milestones.containsKey("warhead")&&(salvages==1||milestones.containsKey("pad"));
            save(route.equals(id)&&built&&salvages<=1?"success":"other_route");
            return;
        }else return;
        save("running");
    }
    static void mark(String key){milestones.putIfAbsent(key,(System.nanoTime()-started)/1_000_000_000);}
    static void save(String status){
        ended=!status.equals("running");
        row.put("status",status);
        row.put("active_s",active/1_000_000_000);
        row.put("online_s",online/1_000_000_000);
        row.put("elapsed_s",(System.nanoTime()-started)/1_000_000_000);
        row.put("ticks",ticks);
        row.put("online_ms",online/1_000_000);
        row.put("avg_tps",online==0?0:ticks*1e9/online);
        row.put("deaths",deaths);
        row.put("salvages",salvages);
        try{
            var tmp=Path.of("solo.tmp");
            Files.writeString(tmp,gson.toJson(row));
            Files.move(tmp,output,StandardCopyOption.REPLACE_EXISTING);
        }catch(java.io.IOException e){ended=true;System.err.println("Solo timer could not save report.");}
    }
}
