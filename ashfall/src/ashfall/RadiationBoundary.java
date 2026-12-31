package ashfall;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import static ashfall.Ashfall.*;

public final class RadiationBoundary {
    private static final class Watch {
        Vec3 last;
        long nextWarning;
        String message;
    }
    private static final WeakHashMap<ServerPlayer,Watch> watches=new WeakHashMap<>();
    static void clear(){watches.clear();}
    private static final String REQUIRED="Full hazmat suit required. Equip hood, coat, pants and boots.";
    private static final String EXIT="Radiation exposure! Leave the area or equip the full hazmat suit.";

    private static boolean active(ServerPlayer p,ServerLevel w){
        return state!=null&&!state.zones.isEmpty()&&w.dimension()==Level.OVERWORLD
            &&p.isAlive()&&p.gameMode()==GameType.SURVIVAL;
    }
    private static void warn(ServerPlayer p,long now,String message){
        var watch=watches.computeIfAbsent(p,k->new Watch());
        if(message.equals(watch.message)&&now<watch.nextWarning)return;
        watch.message=message;
        watch.nextWarning=now+40;
        p.sendOverlayMessage(Component.literal("§e"+message));
    }
    // Treat overlapping zones as one contaminated area for escape. Moving
    // around an obstacle inside must still work after the suit breaks.
    public static boolean deny(ServerPlayer p,ServerLevel w,Vec3 to,boolean teleport){
        if(!active(p,w))return false;
        long now=w.getGameTime();
        double destination=Effects.field(to,now);
        if(destination<=0||Effects.suit(p)==4)return false;
        if(p.level()==w){
            if(p.position().equals(to))return false;
            double current=Effects.field(p.position(),now);
            if(!teleport&&current>0)return false;
            if(teleport&&destination<current&&connected(p.position(),to,now))return false;
        }
        warn(p,now,REQUIRED);
        return true;
    }
    // Only an escape teleport needs this search. Follow overlapping spheres,
    // without letting a lower reading in a disconnected field count as an exit.
    private static boolean connected(Vec3 from,Vec3 to,long now){
        var reached=new ArrayDeque<Zone>();
        var remaining=new HashSet<Zone>();
        for(var zone:state.zones){
            if(now-zone.born()>=Effects.LIFE)continue;
            double r=Charge.of(zone.crystals()).fallout;
            if(from.distanceToSqr(zone.at().center())<r*r)reached.add(zone);
            else remaining.add(zone);
        }
        while(!reached.isEmpty()){
            var zone=reached.removeFirst();
            var center=zone.at().center();
            double r=Charge.of(zone.crystals()).fallout;
            if(to.distanceToSqr(center)<r*r)return true;
            for(var it=remaining.iterator();it.hasNext();){
                var other=it.next();
                double span=r+Charge.of(other.crystals()).fallout;
                if(center.distanceToSqr(other.at().center())<span*span){
                    it.remove();
                    reached.add(other);
                }
            }
        }
        return false;
    }
    static void check(ServerPlayer p,long now){
        if(!active(p,p.level())){
            watches.remove(p);
            return;
        }
        var watch=watches.computeIfAbsent(p,k->new Watch());
        var pos=p.position();
        boolean inside=Effects.field(pos,now)>0;
        // Catch rides and server-driven movement that bypass player packets.
        // Re-evaluate the previous position against the current zones so a new
        // blast never sends a player back to an equally contaminated spot.
        if(inside&&Effects.suit(p)!=4){
            if(watch.last!=null&&Effects.field(watch.last,now)==0){
                p.stopRiding();
                var back=watch.last;
                p.connection.teleport(back.x,back.y,back.z,p.getYRot(),p.getXRot());
                warn(p,now,REQUIRED);
                return;
            }
            warn(p,now,EXIT);
        }else if(!inside&&now%5==0){
            for(var z:state.zones){
                if(now-z.born()>=Effects.LIFE)continue;
                double range=Charge.of(z.crystals()).fallout+4.;
                if(pos.distanceToSqr(z.at().center())<=range*range){
                    warn(p,now,Effects.suit(p)==4?"Radiation ahead. Suit reduces dose by 80%.":REQUIRED);
                    break;
                }
            }
        }
        watch.last=pos;
    }
}
