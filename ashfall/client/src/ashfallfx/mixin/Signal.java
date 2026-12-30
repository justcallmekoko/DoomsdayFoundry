package ashfallfx.mixin;

import ashfallfx.Thermal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class Signal {
    @Inject(method="handleParticleEvent",at=@At("HEAD"),cancellable=true)
    private void receive(ClientboundLevelParticlesPacket packet,CallbackInfo ci){
        var mc=Minecraft.getInstance();
        if(mc.isSameThread()&&mc.level!=null&&Thermal.receive(mc.level,packet))ci.cancel();
    }
}
