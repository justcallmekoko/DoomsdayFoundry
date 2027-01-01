package ashfall.mixin;
import ashfall.AshLayers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class AshChunk {
    @Inject(method="setBlockState",at=@At("RETURN"))
    private void removed(BlockPos pos,BlockState replacement,int flags,CallbackInfoReturnable<BlockState> ci){
        var old=ci.getReturnValue();
        if(((LevelChunk)(Object)this).getLevel() instanceof ServerLevel world)
            ashfall.Shelter.changed(world,pos,old,replacement);
        if(old!=null&&old.getFluidState().isSourceOfType(net.minecraft.tags.FluidTags.WATER)&&((LevelChunk)(Object)this).getLevel() instanceof ServerLevel w)
            AshLayers.waterChanged(w,pos,replacement);
        if(old!=null&&old.is(Blocks.REDSTONE_BLOCK)&&!replacement.is(Blocks.REDSTONE_BLOCK)
            &&((LevelChunk)(Object)this).getLevel() instanceof ServerLevel w)ashfall.LaunchPanel.unplug(w,pos);
        if(old!=null&&old.is(Blocks.LODESTONE)&&!replacement.is(Blocks.LODESTONE)
            &&((LevelChunk)(Object)this).getLevel() instanceof ServerLevel w)ashfall.LaunchPanel.removed(w,pos);
        if(old!=null&&old.is(Blocks.BLAST_FURNACE)&&!replacement.is(Blocks.BLAST_FURNACE)
            &&((LevelChunk)(Object)this).getLevel() instanceof ServerLevel w)ashfall.Centrifuge.broken(w,pos);
        if(old!=null&&old.is(Blocks.SNOW)&&!replacement.is(Blocks.SNOW)
            &&((LevelChunk)(Object)this).getLevel() instanceof ServerLevel w)AshLayers.removed(w,pos);
    }
}
