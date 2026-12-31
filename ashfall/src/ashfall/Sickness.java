package ashfall;

import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.ai.attributes.*;
import static ashfall.Ashfall.*;

final class Sickness {
    // Early symptoms sync with zero penalty through the vanilla attribute protocol.
    private static final Identifier[] markers=new Identifier[6];
    static {
        for(int i=1;i<markers.length;i++)markers[i]=Identifier.fromNamespaceAndPath("ashfall","sickness_"+i);
    }
    static int stage(double d){return d>65?5:d>=35?4:d>=24?3:d>=16?2:d>=8?1:0;}
    // Called once per second outside all fields. Preserve the existing save scale.
    static double recover(double dose){
        int level=stage(dose);
        if(level>=4)return dose;
        return Math.max(0,dose-(level>=2?2.:35.)/MSV_PER_POINT);
    }
    // Keep the original save scale. At 20 TPS each unprotected, dry field
    // sample adds one second of the local rate to the player's dose.
    static final double MSV_PER_POINT=100;
    private static String format(double mSv){
        if(mSv<=0)return "0 µSv";
        if(mSv<.00001)return "<0.01 µSv";
        // Promote a rounded 1000 to the next prefix, even just below a boundary.
        long microHundredths=Math.round(mSv*100_000);
        if(microHundredths<100_000)return String.format(java.util.Locale.ROOT,"%.2f µSv",microHundredths/100.);
        long milliHundredths=Math.round(mSv*100);
        if(milliHundredths<100_000)return String.format(java.util.Locale.ROOT,"%.2f mSv",milliHundredths/100.);
        return String.format(java.util.Locale.ROOT,"%.3f Sv",mSv/1000);
    }
    static String rate(double field){
        return format(field*MSV_PER_POINT*3600)+"/h";
    }
    static String reading(ServerPlayer p){
        return "Dose "+format(state.dose.getOrDefault(p.getUUID(),0.)*MSV_PER_POINT);
    }
    static void sync(ServerPlayer p,double dose){
        int level=p.isCreative()||p.isSpectator()?0:stage(dose);
        var hp=p.getAttribute(Attributes.MAX_HEALTH);
        // Remove the old penalty before applying the new one. Even a temporary
        // overlap can clamp current health during recovery.
        for(int i=1;i<markers.length;i++)if(i!=level)hp.removeModifier(markers[i]);
        if(level!=0&&!hp.hasModifier(markers[level])){
            hp.addTransientModifier(new AttributeModifier(markers[level],level==5?-8:level==4?-4:0,AttributeModifier.Operation.ADD_VALUE));
            if(p.getHealth()>p.getMaxHealth())p.setHealth(p.getMaxHealth());
        }
    }
    private static void sound(ServerPlayer p,String name,float volume){
        var effect=SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("ashfall",name));
        p.connection.send(new ClientboundSoundPacket(Holder.direct(effect),SoundSource.PLAYERS,
            p.getX(),p.getY(),p.getZ(),volume,1,p.getRandom().nextLong()));
    }
    static void update(ServerPlayer p,double r,long t){
        if(!p.isAlive()||p.isCreative()||p.isSpectator()){sync(p,0);return;}
        var key=p.getUUID();
        double before=state.dose.getOrDefault(key,0.);
        double d=r>0?Math.min(120,before+Effects.uptake(r,Effects.suit(p),p.isInWater())):recover(before);
        if(d==0)state.dose.remove(key);else state.dose.put(key,d);
        if(d!=before)save();
        sync(p,d);
        int level=stage(d);
        if(level==0)return;
        p.addEffect(new MobEffectInstance(MobEffects.HUNGER,60,1));
        if(level>=2)p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,60,0));
        if(level>=3)p.addEffect(new MobEffectInstance(MobEffects.NAUSEA,140,0));
        if(level>=3)sound(p,level>=4?"pulse_fast":"pulse",.085f+.025f*level);
        // Give the player time to finish a course of medicine at high doses.
        // New exposure still accumulates throughout the five-second cooldown.
        if(level>=4&&t%60==0&&!p.getCooldowns().isOnCooldown(Workshop.make("antirad")))
            p.hurtServer(p.level(),p.damageSources().magic(),level==5?4:1);
    }
}
