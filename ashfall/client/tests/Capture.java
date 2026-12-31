package ashfallfx.mixin;
import net.minecraft.client.*;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class Capture {
    @Unique private int captures;
    @Unique private long start;
    @Inject(method="renderLevel",at=@At("RETURN"))
    private void capture(CallbackInfo ci){
        if(!Boolean.getBoolean("fx.sickness"))recordFrame();
    }
    @Inject(method="render",at=@At("RETURN"))
    private void afterHud(CallbackInfo ci){
        if(Boolean.getBoolean("fx.sickness"))recordFrame();
    }
    @Unique private void recordFrame(){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null)return;
        if(Boolean.getBoolean("fx.survey")){
            if(new java.io.File(mc.gameDirectory,"finish.now").exists()){mc.stop();return;}
            if(!new java.io.File(mc.gameDirectory,"record.now").exists())return;
        }
        if(start==0){
            if(!new java.io.File(mc.gameDirectory,"capture.now").exists())return;
            start=mc.level.getGameTime();
            System.out.println("FX DISTANCE "+mc.options.getEffectiveRenderDistance()+" tick="+start);
        }
        long age=mc.level.getGameTime()-start;
        if(Boolean.getBoolean("fx.sickness")){
            mc.options.keyUse.setDown(age>=1540&&age<1880&&(age-1540)%150<43);
            if(age%20==0&&age>=captures)System.out.println("SYMPTOM "+age+" stage="+ashfallfx.Symptoms.level(mc.player)+" max="+mc.player.getMaxHealth());
        }
        if(Boolean.getBoolean("fx.movie")){
            if(Boolean.getBoolean("fx.survey")){
                if(age>=captures){
                    captures=(int)age+1;
                    Screenshot.grab(mc.gameDirectory,String.format("take-%08d.png",age),mc.gameRenderer.mainRenderTarget(),1,c->{});
                }
                return;
            }
            int end=Integer.getInteger("fx.length",640);
            if(age<=end&&age>=captures){
                captures=(int)(age)+1;
                Screenshot.grab(mc.gameDirectory,String.format("shot-%04d.png",age),mc.gameRenderer.mainRenderTarget(),1,c->{});
            }
            if(age>end+35)mc.stop();
            return;
        }
        int[] times={10,58,64,90,142,235,330,470};
        if(captures<times.length&&age>=times[captures]){
            String name="frame-"+times[captures++]+".png";
            Screenshot.grab(mc.gameDirectory,name,mc.gameRenderer.mainRenderTarget(),1,c->System.out.println("FX CAPTURE "+name));
        }
        if(age>510)mc.stop();
    }
}
