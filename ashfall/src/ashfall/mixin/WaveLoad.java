package ashfall.mixin;

import ashfall.Ashfall;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
abstract class WaveLoad {
    @Shadow @Final private ServerLevel level;
    @Inject(method="onFullChunkStatusChange",at=@At("RETURN"))
    private void resume(ChunkPos pos,FullChunkStatus status,CallbackInfo ci){
        ashfall.Shelter.chunkChanged(level,pos.pack());
        if(status.isOrAfter(FullChunkStatus.FULL))Ashfall.chunkLoaded(level,pos.pack());
    }
}
