package ashfallfx.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractStringWidget.class)
abstract class MapDrag extends AbstractWidget {
    private MapDrag(){super(0,0,0,0,Component.empty());}
    @Shadow protected abstract boolean handleStyleClick(Style style);
    @Shadow public abstract void visitLines(ActiveTextCollector collector);
    @Unique private Style foundryCell;
    @Unique private double foundryX,foundryY;

    @Inject(method="onClick",at=@At("HEAD"),cancellable=true)
    private void startPan(MouseButtonEvent event,boolean twice,CallbackInfo ci){
        foundryCell=null;
        var mc=Minecraft.getInstance();
        if(!event.isLeftMouse()||!(mc.gui.screen() instanceof DialogScreen<?>))return;
        var finder=new ActiveTextCollector.ClickableStyleFinder(mc.font,(int)event.x(),(int)event.y());
        visitLines(finder);
        var style=finder.result();
        if(style==null||!(style.getClickEvent() instanceof ClickEvent.RunCommand click)
            ||!click.command().matches("/df panel [0-9a-f-]{36} (pick|pan) -?[0-9]{1,2} -?[0-9]"))return;
        foundryCell=style;
        foundryX=event.x();
        foundryY=event.y();
        ci.cancel();
    }

    @Override public void onRelease(MouseButtonEvent event){
        var cell=foundryCell;
        foundryCell=null;
        if(cell==null){super.onRelease(event);return;}
        // One server update on release. Moving the paper right exposes the west.
        int dx=(int)Math.clamp(Math.round((foundryX-event.x())/9),-15,15);
        int dz=(int)Math.clamp(Math.round((foundryY-event.y())/9),-4,4);
        if(dx==0&&dz==0){handleStyleClick(cell);return;}
        String token=((ClickEvent.RunCommand)cell.getClickEvent()).command().split(" ")[2];
        handleStyleClick(cell.withClickEvent(new ClickEvent.RunCommand("/df panel "+token+" pan "+dx+" "+dz)));
    }
}
