package ashfall.mixin;
import ashfall.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Block.class)
abstract class Mining {
    @Inject(method="playerDestroy",at=@At("HEAD"),cancellable=true)
    private void mine(ServerLevel level,ServerPlayer player,BlockPos pos,BlockState state,BlockEntity entity,ItemStack tool,CallbackInfo ci){
        if(state.getBlock()==Blocks.DEEPSLATE_EMERALD_ORE && Ashfall.mine(level,player,pos)) ci.cancel();
    }
}
