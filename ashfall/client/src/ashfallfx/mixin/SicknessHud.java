package ashfallfx.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class SicknessHud {
    @Inject(method="extractEffects",at=@At("TAIL"))
    private void sickness(GuiGraphicsExtractor g,CallbackInfo ci){
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(p==null||(mc.gui.screen()!=null&&mc.gui.screen().showsActiveEffects()))return;
        int stage=ashfallfx.Symptoms.level(p);
        if(stage==0)return;
        int x=g.guiWidth()-25,y=mc.isDemo()?42:27;
        for(var effect:p.getActiveEffects())
            if(effect.showIcon()&&!effect.getEffect().value().isBeneficial())x-=25;
        g.blitSprite(GuiPipeline.TEXTURED,Identifier.withDefaultNamespace("hud/effect_background"),x,y,24,24);
        int color=stage>=5?0xffff5342:stage>=4?0xffff922a:0xffffdb40;
        g.blitSprite(GuiPipeline.TEXTURED,Identifier.fromNamespaceAndPath("ashfallfx","hud/radiation"),x+3,y+3,18,18,color);
    }
}
