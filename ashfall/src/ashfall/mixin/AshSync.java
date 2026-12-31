package ashfall.mixin;
import ashfall.AshLayers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.*;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerChunkSender.class)
abstract class AshSync {
    @Inject(method="sendChunk",at=@At("HEAD"))
    private static void flatten(ServerGamePacketListenerImpl connection,ServerLevel w,LevelChunk chunk,CallbackInfo ci){
        AshLayers.flatten(w,chunk);
    }
    @Inject(method="sendChunk",at=@At("RETURN"))
    private static void sync(ServerGamePacketListenerImpl connection,ServerLevel w,LevelChunk chunk,CallbackInfo ci){
        AshLayers.sync(connection,w,chunk.getPos());
    }
}
