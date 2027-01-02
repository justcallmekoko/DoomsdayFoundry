package ashfallfx.mixin;

import ashfallfx.Atlas;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogConnectionAccess;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.core.Holder;
import net.minecraft.server.dialog.Dialog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
abstract class MapRefresh {
    // Screen changes resync the pointer. Only consume replies to atlas requests.
    @Inject(method="showDialog(Lnet/minecraft/core/Holder;Lnet/minecraft/client/gui/screens/dialog/DialogConnectionAccess;Lnet/minecraft/client/gui/screens/Screen;)V",
        at=@At("HEAD"),cancellable=true)
    private void updateAtlas(Holder<Dialog> next,DialogConnectionAccess access,Screen current,CallbackInfo ci){
        if(Atlas.surface(next.value(),current)||current instanceof Atlas.Host host&&host.refreshAtlas(next.value()))ci.cancel();
    }
}
