package ashfall;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;

// Optional DH 3.5 bridge. Normal chunk saves remain the fallback for unloaded chunks.
final class DistantTerrain {
    static final LinkedHashMap<ChunkPos,Long> pending=new LinkedHashMap<>();
    static int sent;
    private static DistantTerrain bridge;
    private final Method level,busy,save;
    private final Constructor<?> chunk;
    private final Object api;
    private static Class<?> type(String name)throws ClassNotFoundException{
        return Class.forName("com.seibel.distanthorizons."+name);
    }
    private DistantTerrain()throws ReflectiveOperationException{
        var world=type("core.wrapperInterfaces.world.ILevelWrapper");
        var server=type("core.api.internal.ServerApi");
        level=type("common.wrappers.world.ServerLevelWrapper").getMethod("getWrapper",ServerLevel.class);
        chunk=type("common.wrappers.chunk.ChunkWrapper").getConstructor(ChunkAccess.class,world);
        busy=type("core.api.internal.SharedApi").getMethod("isChunkAtChunkPosAlreadyUpdating",world,int.class,int.class);
        api=server.getField("INSTANCE").get(null);
        save=server.getMethod("serverChunkSaveEvent",type("core.wrapperInterfaces.chunk.IChunkWrapper"),world);
    }
    static void start(){
        pending.clear();
        sent=0;
        bridge=null;
        if(!FabricLoader.getInstance().isModLoaded("distanthorizons"))return;
        try{bridge=new DistantTerrain();}
        catch(ReflectiveOperationException|RuntimeException|LinkageError e){disable(e);}
    }
    private static void disable(Throwable e){
        bridge=null;
        pending.clear();
        System.err.println("DoomsdayFoundry using normal distant terrain saves: "+e);
    }
    static void changed(ChunkPos c,long now){
        if(bridge!=null&&pending.size()<4096)pending.putIfAbsent(c,now);
    }
    static void tick(ServerLevel w,long now){
        if(pending.isEmpty())return;
        try{
            Object world=bridge.level.invoke(null,w);
            for(int n=Math.min(24,pending.size());n>0;n--){
                var entry=pending.pollFirstEntry();
                var c=entry.getKey();
                long age=now-entry.getValue();
                // Allow lighting to settle. Rotate busy chunks without blocking other updates.
                if(age<4||(boolean)bridge.busy.invoke(null,world,c.x(),c.z())){
                    if(age<80)pending.put(c,entry.getValue());
                    continue;
                }
                var live=w.getChunkSource().getChunkNow(c.x(),c.z());
                if(live==null)continue;
                bridge.save.invoke(bridge.api,bridge.chunk.newInstance(live,world),world);
                sent++;
            }
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){disable(e);}
    }
}
