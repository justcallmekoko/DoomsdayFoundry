package ashfallfx.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class Distortion {
    @org.spongepowered.asm.mixin.Unique private MobEffectInstance ashfallNausea;
    @Inject(method="getEffectBlendFactor",at=@At("RETURN"),cancellable=true)
    private void strength(Holder<MobEffect> effect,float partial,CallbackInfoReturnable<Float> ci){
        if(!effect.equals(MobEffects.NAUSEA)||(Object)this!=Minecraft.getInstance().player)return;
        int stage=ashfallfx.Symptoms.level((LivingEntity)(Object)this);
        var nausea=((LivingEntity)(Object)this).getEffect(effect);
        if(nausea==null||nausea.isInfiniteDuration()||nausea.getDuration()>140){ashfallNausea=null;return;}
        if(stage>=3)ashfallNausea=nausea;
        if(nausea!=ashfallNausea)return;
        // Fade the remaining sickness effect without clearing an unrelated potion.
        float strength=stage==5?1:stage==4?.7f:stage==3?.4f:.4f*Math.clamp(nausea.getDuration()/140f,0f,1f);
        ci.setReturnValue(ci.getReturnValue()*strength);
    }
}
