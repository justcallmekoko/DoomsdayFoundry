package ashfall.mixin;

import ashfall.RadiationBoundary;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class BoundaryMovement {
    @Shadow public ServerPlayer player;

    @Inject(method="handlePlayerPositionChange",at=@At("HEAD"),cancellable=true)
    private void boundary(double x,double y,double z,float yaw,float pitch,boolean ground,boolean collision,CallbackInfo ci){
        if(RadiationBoundary.deny(player,player.level(),new Vec3(x,y,z),false)){
            player.connection.teleport(player.getX(),player.getY(),player.getZ(),player.getYRot(),player.getXRot());
            ci.cancel();
        }
    }
}
