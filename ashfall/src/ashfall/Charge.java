package ashfall;

// Continuous game balance, in Minecraft blocks. Only the final rasterized distances are rounded.
final class Charge {
    final double scale,slow;
    final int radius,reach,fallout;
    static final boolean LARGE=!Boolean.getBoolean("ashfall.compact");
    final boolean compact;
    private Charge(long crystals,boolean compact){
        this.compact=compact;
        double n=crystals>0?crystals:3; // existing worlds and items
        scale=.8+8.2*n/(120+n);
        slow=1+.5*scale;
        radius=(int)Math.round(26+10*(scale-1));
        reach=(int)Math.round(48*scale);
        fallout=Math.max((int)Math.round(96*scale),fringe()+32);
    }
    static Charge of(long n){return atLaunch(n,LARGE);}
    static Charge atLaunch(long n,boolean large){return new Charge(n,!large);}
    static Charge compact(long n){return new Charge(n,true);}
    int devastation(){
        double extra=Math.max(0,scale-1);
        if(compact)return (int)Math.round(extra*(31+9*extra));
        // Map art reference: 13 million square blocks at the 64 kg game setting.
        // Bound terrain work at high settings and retain the small starter footprint.
        double u=extra/(.8+8.2*64/184-1);
        return (int)Math.round(4068*u*u/(1+u*u));
    }
    int fringe(){
        int core=Math.max(radius,devastation());
        return core+Math.max(24,core/3);
    }
    // Gameplay clocks in server ticks. The default 3 kg has scale 1.
    long halfLife(){return Math.round(72000*scale*scale);}
    int ashDuration(){return (int)Math.round(18000*scale);}
    int ashReach(){int wind=(int)Math.round(64*scale)*16;return compact?wind:Math.max(wind,4*fallout);}
    int waveRadius(){return Math.max(reach,devastation()+32);}
    int margin(){return Math.max(fringe(),waveRadius());}
    int chunks(){return (radius+15)/16;}
    int warning(){return fallout+32;}
}
