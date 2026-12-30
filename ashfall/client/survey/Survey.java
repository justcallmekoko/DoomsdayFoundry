package ashfall;
import carpet.*;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;
import java.nio.file.*;
import java.util.Set;
import static ashfall.Ashfall.*;

// Temporary test extension. Read terrain independently of the sweep and animate the spectator.
public class Survey implements ModInitializer,CarpetExtension {
    boolean hit,finished;
    int orbit;
    int logs=-1,leaves=-1;
    public void onInitialize(){CarpetServer.manageExtension(this);}
    public void onTick(MinecraftServer s){
        var w=s.overworld();
        if(w.players().isEmpty()||state==null)return;
        if(!state.zones.isEmpty())hit=true;
        if(hit&&state.zones.getFirst().at().x()==-191){
            long age=w.getGameTime()-state.zones.getFirst().born();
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
