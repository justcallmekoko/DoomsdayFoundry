package ashfall.mixin;

import ashfall.Book;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.network.protocol.game.ServerboundPlaceRecipePacket;

@Mixin(net.minecraft.server.network.ServerGamePacketListenerImpl.class)
abstract class BookPlace {
    @Shadow public ServerPlayer player;

    @Inject(method="handlePlaceRecipe",at=@At(value="INVOKE",
        target="Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V",shift=At.Shift.AFTER),cancellable=true)
    private void placeWorkshop(ServerboundPlaceRecipePacket packet,CallbackInfo ci){
        if(Book.place(player,packet))ci.cancel();
    }
}
