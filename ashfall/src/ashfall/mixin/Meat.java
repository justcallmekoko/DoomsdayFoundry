package ashfall.mixin;
import ashfall.Ashfall;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class Meat {
    @Inject(method="setRemoved",at=@At("TAIL"))
    private void forgetDose(Entity.RemovalReason reason,CallbackInfo ci){
        ashfall.Wildlife.removed((Entity)(Object)this,reason);
    }
    @Inject(method="spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/entity/item/ItemEntity;",at=@At("RETURN"))
    private void drops(ServerLevel level,ItemStack stack,Vec3 offset,CallbackInfoReturnable<ItemEntity> ci){
        Ashfall.taint(level,(Entity)(Object)this,ci.getReturnValue());
    }
}
