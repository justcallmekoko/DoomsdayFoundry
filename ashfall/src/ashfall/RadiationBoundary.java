package ashfall;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import static ashfall.Ashfall.*;

public final class RadiationBoundary {
    private static final WeakHashMap<ServerPlayer,Vec3> lastPositions=new WeakHashMap<>();
    static void clear(){lastPositions.clear();}

    private static boolean active(ServerPlayer p,ServerLevel w){
        return state!=null&&!state.zones.isEmpty()&&w.dimension()==Level.OVERWORLD
            &&p.isAlive()&&p.gameMode()==GameType.SURVIVAL;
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
            lastPositions.remove(p);
            return;
        }
        var last=lastPositions.get(p);
        var pos=p.position();
        boolean inside=Effects.field(pos,now)>0;
        // Catch rides and server-driven movement that bypass player packets.
        // Re-evaluate the previous position against the current zones so a new
        // blast never sends a player back to an equally contaminated spot.
        if(inside&&Effects.suit(p)!=4&&last!=null&&Effects.field(last,now)==0){
            p.stopRiding();
            p.connection.teleport(last.x,last.y,last.z,p.getYRot(),p.getXRot());
            return;
        }
        lastPositions.put(p,pos);
    }
}
