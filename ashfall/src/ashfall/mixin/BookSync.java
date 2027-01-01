package ashfall.mixin;

import ashfall.Book;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.stats.ServerRecipeBook.class)
abstract class BookSync {
    @Inject(method="sendInitialRecipeBook",at=@At("TAIL"))
    private void sendWorkshop(ServerPlayer player,CallbackInfo ci){
        Book.sync(player,true);
    }
}
