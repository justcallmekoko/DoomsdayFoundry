package ashfall;

import net.minecraft.core.particles.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import static net.minecraft.core.particles.ParticleTypes.*;
import static ashfall.Effects.particles;

final class Exhaust {
    static final ParticleOptions hot=new DustColorTransitionOptions(0xfff7ce,0xff962b,1.25f);
    static final ParticleOptions ember=new DustColorTransitionOptions(0xff861d,0x6a3120,1.05f);

    static double burn(int duration,long age){
        int cutoff=Math.min(180,duration/2);
        return Math.clamp((cutoff-age)/18.,0.,1.);
    }

    static void jet(ServerLevel w,ParticleOptions type,Vec3 at,Vec3 velocity){
        // A zero-count particle packet carries a single directed velocity.
        w.sendParticles(type,true,true,at.x,at.y,at.z,0,velocity.x,velocity.y,velocity.z,1);
    }

    static void render(ServerLevel w,Ashfall.Flight f,Vec3 head,Vec3 forward,long age){
        double power=burn(f.duration(),age);
        if(power<=0||w.players().stream().noneMatch(p->p.position().distanceToSqr(head)<240*240))return;
        var nozzle=head.subtract(forward.scale(2.82));
        var pad=f.start().center().add(0,.56,0);
        double clearance=nozzle.y-pad.y;
        double length=Math.min(clearance, power*(2.7+.35*Math.sin(age*2.4)+.2*Math.cos(age*.83)));
        var tip=nozzle.subtract(forward.scale(length));
        particles(w,hot,nozzle,4,.09,.008);
        for(int i=1;i<=3;i++){
            var at=nozzle.lerp(tip,i/4.);
            if(i==1)particles(w,FLAME,at,2,.1,.01);
            jet(w,FLAME,at,forward.scale(-.22*power));
        }
        particles(w,ember,tip,3,.2,.025);
        particles(w,LARGE_SMOKE,tip,3,.23,.038);
        // Wide, slower smoke survives the flame and curls upward behind it.
        particles(w,CAMPFIRE_COSY_SMOKE,tip,5,.42,.025);
        if(age%2==0)particles(w,CAMPFIRE_SIGNAL_SMOKE,tip,3,.6,.02);
        if(clearance<6){
            for(int i=0;i<4;i++){
                double angle=age*2.4+i*Math.PI/2;
                var outward=new Vec3(Math.cos(angle),.08,Math.sin(angle));
                jet(w,CLOUD,pad.add(outward.scale(.7)),outward.scale(.34));
                particles(w,CAMPFIRE_COSY_SMOKE,pad.add(outward.scale(1.6)),2,.45,.035);
            }
        }
    }
}
