package ashfallfx.mixin;

import ashfallfx.Thermal;
import ashfallfx.AshTint;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class Signal {
    @Inject(method="handleLogin",at=@At("RETURN"))
    private void login(ClientboundLoginPacket packet,CallbackInfo ci){AshTint.clear();}
    @Inject(method="handleRespawn",at=@At("HEAD"))
    private void respawn(ClientboundRespawnPacket packet,CallbackInfo ci){
        var mc=Minecraft.getInstance();
        if(mc.isSameThread()&&mc.level!=null&&packet.commonPlayerSpawnInfo().dimension()!=mc.level.dimension())AshTint.clear();
    }
    @Inject(method="handleForgetLevelChunk",at=@At("RETURN"))
    private void forget(ClientboundForgetLevelChunkPacket packet,CallbackInfo ci){AshTint.forget(packet.pos());}
    @Inject(method="handleBlockEvent",at=@At("HEAD"),cancellable=true)
    private void ash(ClientboundBlockEventPacket packet,CallbackInfo ci){
        var mc=Minecraft.getInstance();
        if(mc.isSameThread()&&mc.level!=null&&packet.getBlock()==Blocks.SNOW
                &&(packet.getB0()==213||packet.getB0()==214)){
            boolean row=packet.getB0()==214;
            for(int n=0;n<(row?8:1);n++){
                if(row&&(packet.getB1()&(1<<n))==0)continue;
                var pos=packet.getPos().east(n);
                AshTint.mark(pos,row||packet.getB1()==1);
                var s=mc.level.getBlockState(pos);
                if(s.is(Blocks.SNOW))mc.level.setBlocksDirty(pos,s,s);
            }
            ci.cancel();
        }
    }
    @Inject(method="handleParticleEvent",at=@At("HEAD"),cancellable=true)
    private void receive(ClientboundLevelParticlesPacket packet,CallbackInfo ci){
        var mc=Minecraft.getInstance();
        if(mc.isSameThread()&&mc.level!=null&&Thermal.receive(mc.level,packet))ci.cancel();
    }
}
