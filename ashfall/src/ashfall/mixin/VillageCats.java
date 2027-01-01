package ashfall.mixin;

import ashfall.Ashfall;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.CatSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// The village and hut spawner checks space but skips normal spawn rules.
@Mixin(CatSpawner.class)
abstract class VillageCats {
    @Inject(method="spawnCat",at=@At("HEAD"),cancellable=true)
    private void habitat(BlockPos pos,ServerLevel level,boolean persistent,CallbackInfo ci){
        if(Ashfall.irradiated(level,pos))ci.cancel();
    }
}
