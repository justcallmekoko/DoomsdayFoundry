package ashfall.mixin;

import ashfall.BlastDrops;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(Containers.class)
abstract class ChestSpill {
    @ModifyArg(method="dropItemStack",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"),index=0)
    private static Entity protect(Entity item){
        if(item instanceof ItemEntity drop&&BlastDrops.protecting(item.level())){
            drop.setPermanentlyInvulnerable(true);
            // Exempt the contents from despawn and merging into vulnerable debris.
            drop.setUnlimitedLifetime();
        }
        return item;
    }
}
