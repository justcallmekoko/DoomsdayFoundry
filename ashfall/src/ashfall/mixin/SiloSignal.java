package ashfall.mixin;

import ashfall.Sites;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
abstract class SiloSignal {
    @Inject(method="setLoaded",at=@At("RETURN"))
    private void observeSilo(boolean loaded,CallbackInfo ci){
        Sites.observeChunk((LevelChunk)(Object)this,loaded);
    }
}
