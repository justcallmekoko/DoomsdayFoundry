package ashfallfx.mixin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.core.particles.ParticleTypes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class AshTiming {
    @Unique private boolean loggedAsh;
    @Inject(method="handleParticleEvent",at=@At("HEAD"))
    private void measureAsh(ClientboundLevelParticlesPacket p,CallbackInfo ci){
        var mc=Minecraft.getInstance();
        if(!loggedAsh&&mc.isSameThread()&&mc.level!=null&&p.particle().getType()==ParticleTypes.WHITE_ASH){
            loggedAsh=true;
            System.out.println("FX FIRST ASH tick="+mc.level.getGameTime());
        }
    }
}
