package ashfallfx;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

// Chunk meshing can run on worker threads.
public final class AshTint {
    private static final ConcurrentHashMap<Long,Set<Long>> chunks=new ConcurrentHashMap<>();
    public static void clear(){chunks.clear();}
    public static void forget(ChunkPos pos){chunks.remove(pos.pack());}
    public static void mark(BlockPos p,boolean ash){
        long key=ChunkPos.containing(p).pack();
        if(ash)chunks.computeIfAbsent(key,k->ConcurrentHashMap.newKeySet()).add(p.asLong());
        else{
            var entries=chunks.get(key);
            if(entries!=null&&entries.remove(p.asLong())&&entries.isEmpty())chunks.remove(key);
        }
    }
    public static boolean contains(BlockPos pos){
        var entries=chunks.get(ChunkPos.containing(pos).pack());
        return entries!=null&&entries.contains(pos.asLong());
    }
}
