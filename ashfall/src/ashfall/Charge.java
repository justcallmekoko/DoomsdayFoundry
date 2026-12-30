package ashfall;

// Continuous game balance, in Minecraft blocks. Only the final rasterized distances are rounded.
final class Charge {
    final double scale,slow;
    final int radius,reach,fallout;
    private Charge(long crystals){
        double n=crystals>0?crystals:3; // existing worlds and items
        scale=.8+8.2*n/(120+n);
        slow=1+.5*scale;
        radius=(int)Math.round(26+10*(scale-1));
        reach=(int)Math.round(48*scale);
        fallout=Math.max((int)Math.round(96*scale),fringe()+32);
    }
    static Charge of(long n){return new Charge(n);}
    int devastation(){
        double extra=Math.max(0,scale-1);
        return (int)Math.round(extra*(31+9*extra));
    }
    int fringe(){
        int core=Math.max(radius,devastation());
        return core+Math.max(24,core/3);
    }
    int ashReach(){return (int)Math.round(64*scale)*16;}
    int waveRadius(){return Math.max(reach,devastation()+32);}
    int margin(){return Math.max(fringe(),waveRadius());}
    int chunks(){return (radius+15)/16;}
    int warning(){return fallout+32;}
}
