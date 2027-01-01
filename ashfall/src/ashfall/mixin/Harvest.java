package ashfall.mixin;

import ashfall.Water;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.entity.Entity;

@Mixin(Block.class)
abstract class Harvest {
    @Inject(method="getDrops",at=@At("RETURN"),cancellable=true)
    private static void harvest(BlockState s,ServerLevel w,BlockPos pos,BlockEntity tile,Entity who,ItemInstance tool,
                                CallbackInfoReturnable<List<ItemStack>> ci){
        var drops=ci.getReturnValue();
        var result=Water.harvest(s,w,pos,drops);
        if(result!=drops)ci.setReturnValue(result);
    }
}
