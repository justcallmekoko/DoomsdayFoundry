package ashfall;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import static ashfall.Ashfall.*;

// Minecraft blocks above the first free surface cell. Trees, roofs and water count.
record Airburst(int height) {
    static int surface(ServerLevel w,Point p){
        return w.getHeight(Heightmap.Types.MOTION_BLOCKING,p.x(),p.z());
    }
    static int scaled(int value,Charge c){
        return (int)Math.round(value*Math.sqrt(c.scale/Charge.of(64).scale));
    }
    static int offset(String token,Charge c){
        return switch(token){
            case "low" -> scaled(16,c);
            case "high" -> scaled(96,c);
            case "extreme" -> scaled(224,c);
            default -> {
                if(!token.startsWith("agl:"))yield -1;
                int h=Integer.parseInt(token.substring(4));
                if(h<0||h>384)throw new NumberFormatException();
                yield h;
            }
        };
    }
    static Flight resolve(ServerLevel w,Flight f){
        if(f.offsets()==null)return f;
        var points=new ArrayList<Point>();
        for(int i=0;i<f.targets().size();i++){
            var p=f.targets().get(i);
            int h=f.offsets().get(i);
            points.add(h<0?p:new Point(p.x(),surface(w,p)+h,p.z()));
        }
        return new Flight(f.start(),points,f.launch(),f.duration(),f.charges(),f.large());
    }
    int mode(Charge c){return height>=scaled(192,c)?3:height>=scaled(64,c)?2:1;}
    int cue(Charge c){return (mode(c)-1)*512+(height>64?Math.min(height,508)+3:height);}
    int scar(Charge c){return mode(c)==3?0:mode(c)==2?c.devastation()/3:c.devastation();}
    int fringe(Charge c){return mode(c)==3?0:mode(c)==2?Math.max(c.reach,c.fringe()/2):c.fringe();}
    int fallout(Charge c){return mode(c)==3?0:mode(c)==2?c.fallout/3:c.fallout;}
    int ash(Charge c){return mode(c)==3?0:mode(c)==2?c.ashReach()/4:c.ashReach();}
    int wave(Charge c){return mode(c)==3?Math.min(144,c.reach):mode(c)==2?Math.max(c.reach,fringe(c)):c.waveRadius();}
    void start(ServerLevel w,Point at,Charge c,long now){
        for(var p:w.players())if(p.distanceToSqr(at.center())<4096.*4096.)
            Sickness.sound(p,"rumble",(float)(.75/(1+p.position().distanceTo(at.center())/480)));
        if(mode(c)!=3){
            var land=new Scour(at,fringe(c),now);
            land.scorch=scar(c);
            land.airborne=true;
            state.scars.add(land);
        }
        state.waves.add(new Shockwave(at,wave(c),now,mode(c)==1?c.margin():wave(c)));
        if(mode(c)==3)Pulse.start(w,at);
    }
}
