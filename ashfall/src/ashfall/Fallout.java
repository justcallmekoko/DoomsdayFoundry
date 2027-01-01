package ashfall;

import java.util.*;
import net.minecraft.world.phys.Vec3;
import static ashfall.Ashfall.*;

// Gson persists the original array of zones. Local readings use a transient
// 512-block grid, and short-lived weather never scans all historical strikes.
final class Fallout extends ArrayList<Zone> {
    private transient Map<Long,List<Zone>> cells;
    private transient List<Zone> weather;
    private transient int revision;
    private transient long last;

    boolean migrate(long now){
        if(stream().noneMatch(z->z.initial()==0))return false;
        removeIf(z->z.initial()==0&&now-z.born()>=72000);
        replaceAll(z->{
            if(z.initial()!=0)return z;
            long age=Math.max(0,now-z.born());
            double remaining=1-age/72000.;
            return new Zone(z.at(),z.born(),z.crystals(),
                remaining/Math.pow(.5,age/(double)z.charge().halfLife()),true);
        });
        cells=null;
        return true;
    }
    Map<Long,List<Zone>> grid(){index();return cells;}
    static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
    private void index(){
        if(cells!=null&&revision==modCount)return;
        cells=new HashMap<>();
        weather=new ArrayList<>(this);
        revision=modCount;
        for(var zone:this){
            int r=zone.radius();
            if(r==0)r=Pulse.RADIUS;
            int x=zone.at().x(),z=zone.at().z();
            for(int i=(x-r)>>9;i<=(x+r)>>9;i++)
                for(int j=(z-r)>>9;j<=(z+r)>>9;j++)
                    cells.computeIfAbsent(key(i,j),k->new ArrayList<>()).add(zone);
        }
    }
    List<Zone> local(Vec3 pos){
        index();
        return cells.getOrDefault(key((int)Math.floor(pos.x)>>9,(int)Math.floor(pos.z)>>9),List.of());
    }
    List<Zone> weather(long now){
        index();
        if(now<last)weather=new ArrayList<>(this);
        if(now!=last)weather.removeIf(z->{
            var c=z.charge();
            return z.ashRange(c)==0||now-z.born()>Math.ceil(140*c.slow)+z.duration(c)+z.ashRange(c)/2.;
        });
        last=now;
        return weather;
    }
}
