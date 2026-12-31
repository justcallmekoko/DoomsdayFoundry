package ashfall.mixin;

import ashfall.Ashfall;
import ashfall.Sites;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftServer.class)
abstract class WorldSave {
    // Carpet fires onServerClosed at the start of stopServer, before the final save.
    @Inject(method="stopServer",at=@At("RETURN"))
    private void release(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        Ashfall.closed();
    }
    @Inject(method="saveAllChunks",at=@At("HEAD"))
    private void flushWorld(CallbackInfoReturnable<Boolean> ci){
        Ashfall.drain();
        Sites.refresh(((MinecraftServer)(Object)this).overworld());
    }
}
