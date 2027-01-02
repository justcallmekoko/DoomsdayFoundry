package ashfallfx.mixin;

import ashfallfx.Atlas;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.Dialog;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DialogScreen.class)
abstract class MapDrag extends Screen implements Atlas.Host {
    protected MapDrag(Component title){super(title);}
    @Shadow @Final private Dialog dialog;
    @Shadow private Button warningButton;
    @Unique private Atlas foundryAtlas;

    @Inject(method="init",at=@At("TAIL"))
    private void attachAtlas(CallbackInfo ci){
        if(foundryAtlas==null)foundryAtlas=Atlas.read(dialog);
        if(foundryAtlas==null)return;
        installAtlas();
    }

    @Override public boolean refreshAtlas(Dialog next){
        if(foundryAtlas==null||!foundryAtlas.waiting())return false;
        Atlas replacement=Atlas.read(next);
        if(replacement==null)return false;
        if(foundryAtlas.extend(replacement))return true;
        foundryAtlas=replacement;
        installAtlas();
        return true;
    }

    @Unique private void installAtlas(){
        clearWidgets();
        addRenderableWidget(foundryAtlas);
        foundryAtlas.layout(width,height);
        warningButton.setPosition(width-22,2);
        addRenderableWidget(warningButton);
    }

    @Inject(method="repositionElements",at=@At("TAIL"))
    private void resizeAtlas(CallbackInfo ci){
        if(foundryAtlas!=null){
            foundryAtlas.layout(width,height);
            warningButton.setPosition(width-22,2);
        }
    }
}
