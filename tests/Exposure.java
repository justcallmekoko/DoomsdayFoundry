package ashfallfx;

import net.minecraft.world.phys.Vec3;

public class Exposure {
    static float response(int fps) {
        Thermal.stops=0;
        Thermal.meterTime=-1;
        for(int i=0;i<=fps;i++)Thermal.adapt(20.0*i/fps,4);
        return Thermal.stops;
    }
    public static void main(String[] args) {
        byte[] shore={1,1,1,1,-2,-2,1,-2,-2};
        var outline=MapContours.expand(shore,3,3);
        assert outline.length==144;
        for(byte b:outline)assert b==1||b==-2;
        assert outline[4*12+4]==1&&outline[5*12+5]==-2;
        var point=MapContours.expand(new byte[]{0,0,0,0,5,0,0,0,0},3,3);
        assert point[5*12+5]==5;
        var burst=new Thermal.Burst(Vec3.ZERO,0,true,0,6,null);
        var synced=new Thermal.Burst(Vec3.ZERO,3480,true,0,3.65f,new Thermal.Terrain());
        assert synced.life()==7628;
        Thermal.live.add(synced);
        Thermal.expire(synced.tick()+3000);
        assert Thermal.live.contains(synced);
        Thermal.overflow.add(synced);
        Thermal.expire(3479);
        assert Thermal.live.contains(synced)&&Thermal.overflow.contains(synced);
        Thermal.expire(3480+synced.life());
        assert Thermal.live.isEmpty()&&Thermal.overflow.isEmpty();
        Thermal.live.add(synced);
        Thermal.expire(0);
        assert Thermal.live.isEmpty();
        Thermal.vp.setPerspective((float)Math.toRadians(70),16f/9f,.1f,5000);
        var front=new Vec3(0,-10,-365);
        float peak=Thermal.meter(burst,front,1);
        assert peak>4;
        assert Thermal.meter(burst,front,0)==0;
        assert Thermal.meter(burst,front,41)==0;
        assert Thermal.meter(burst,new Vec3(350,-10,-365),1)<peak*.65f;
        assert Thermal.meter(burst,new Vec3(0,-10,365),1)==0;
        assert Thermal.meter(new Thermal.Burst(Vec3.ZERO,0,false,0,6,null),front,1)==0;
        assert Thermal.opening(front,6,v->true)==1;
        assert Thermal.opening(front,6,v->false)==0;
        assert Thermal.opening(front,6,v->v.y>0)==.8f;
        assert Thermal.opening(front,6,v->v.length()<48.001)==1;
        float closed=response(30);
        assert closed>3.9f && Math.abs(closed-response(144))<.001;
        assert Thermal.adapt(20,0)==Thermal.stops && Thermal.stops>3.9f;
        assert Thermal.adapt(40,0)<2;
        for(int i=3;i<14;i++)Thermal.adapt(20*i,0);
        assert Thermal.stops==0;
        System.out.println("Exposure timing, aim and recovery passed");
    }
}
