package ashfall.mixin;
import ashfall.Sites;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkGenerator.class)
abstract class Decoration {
    @Inject(method="applyBiomeDecoration",at=@At("TAIL"))
    private void generate(WorldGenLevel level,ChunkAccess chunk,StructureManager manager,CallbackInfo ci){
        if(level.getLevel().dimension()==Level.OVERWORLD) Sites.generate(level,chunk.getPos());
    }
}
