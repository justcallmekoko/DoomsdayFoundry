package ashfall.mixin;

import ashfall.RadiationBoundary;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(ServerPlayer.class)
abstract class BoundaryTeleport {
    @Inject(method="teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/server/level/ServerPlayer;",
        at=@At("HEAD"),cancellable=true)
    private void boundary(TeleportTransition change,CallbackInfoReturnable<ServerPlayer> ci){
        var p=(ServerPlayer)(Object)this;
        var dest=PositionMoveRotation.calculateAbsolute(PositionMoveRotation.of(p),
            PositionMoveRotation.of(change),change.relatives());
        if(RadiationBoundary.deny(p,change.newLevel(),dest.position(),true))ci.setReturnValue(null);
    }
    @Inject(method="teleportTo(DDD)V",at=@At("HEAD"),cancellable=true)
    private void absolute(double x,double y,double z,CallbackInfo ci){
        var p=(ServerPlayer)(Object)this;
        if(RadiationBoundary.deny(p,p.level(),new Vec3(x,y,z),true))ci.cancel();
    }
    @Inject(method="teleportRelative",at=@At("HEAD"),cancellable=true)
    private void relative(double x,double y,double z,CallbackInfo ci){
        var p=(ServerPlayer)(Object)this;
        if(RadiationBoundary.deny(p,p.level(),p.position().add(x,y,z),true))ci.cancel();
    }
}
