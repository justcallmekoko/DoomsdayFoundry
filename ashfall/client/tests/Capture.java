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
        if(!Boolean.getBoolean("fx.sickness")&&!Boolean.getBoolean("fx.recipes"))recordFrame();
    }
    @Inject(method="render",at=@At("RETURN"))
    private void afterHud(CallbackInfo ci){
        if(Boolean.getBoolean("fx.sickness"))recordFrame();
        if(Boolean.getBoolean("fx.recipes"))recipeFrame();
        if(Boolean.getBoolean("fx.creative"))creativeFrame();
    }
    @Unique private void creativeFrame(){
        var mc=Minecraft.getInstance();
        if(captures==4){
            if(mc.level==null&&mc.gui.overlay()==null&&++start>90)mc.stop();
            return;
        }
        if(mc.player==null||!new java.io.File(mc.gameDirectory,"search.now").exists())return;
        try{
            var type=net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen.class;
            if(start==0){
                var screen=new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(mc.player,mc.level.enabledFeatures(),false);
                mc.gui.setScreen(screen);
                var select=type.getDeclaredMethod("selectTab",net.minecraft.world.item.CreativeModeTab.class);
                select.setAccessible(true);
                select.invoke(screen,net.minecraft.world.item.CreativeModeTabs.searchTab());
                start=mc.level.getGameTime();
            }
            if(captures==3){
                if(mc.level.getGameTime()-start>75){
                    captures++;
                    start=0;
                    mc.player.connection.getConnection().disconnect(net.minecraft.network.chat.Component.literal("Test complete"));
                }
                return;
            }
            var screen=type.cast(mc.gui.screen());
            var field=type.getDeclaredField("searchBox");
            field.setAccessible(true);
            var box=(net.minecraft.client.gui.components.EditBox)field.get(screen);
            var refresh=type.getDeclaredMethod("refreshSearchResults");
            refresh.setAccessible(true);
            long age=mc.level.getGameTime()-start;
            if(captures==0){
                for(String query:new String[]{"geiger","doomsday"}){
                    box.setValue(query);
                    refresh.invoke(screen);
                    var items=screen.getMenu().items;
                    System.out.println("Search "+box.getValue()+" "+items.size()+" recipes "+mc.player.getRecipeBook().getCollections().size());
                    if(items.size()!=(query.equals("geiger")?1:22)||items.stream().anyMatch(i->i.getCount()!=1))
                        throw new IllegalStateException(query+" results "+items);
                }
                mc.gui.toastManager().clear();
                captures++;
            }else if(age>25&&captures==1){
                Screenshot.grab(mc.gameDirectory,"creative.png",mc.gameRenderer.mainRenderTarget(),1,c->{});
                captures++;
            }else if(age>55){
                System.out.println("CREATIVE SEARCH OK");
                captures++;
                mc.player.closeContainer();
            }
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    @Unique private String recipeId="";
    @Unique private void findRecipes(Minecraft mc){
        try{
            var screen=net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen.class;
            var component=net.minecraft.client.gui.screens.recipebook.RecipeBookComponent.class;
            var field=screen.getDeclaredField("recipeBookComponent");
            field.setAccessible(true);
            var panel=field.get(mc.gui.screen());
            var search=component.getDeclaredField("searchBox");
            search.setAccessible(true);
            var box=(net.minecraft.client.gui.components.EditBox)search.get(panel);
            if(box!=null&&!box.getValue().equals("doomsday"))box.setValue("doomsday");
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    @Unique private int buildPhase;
    @Unique private String lastChart;
    @Unique private int wideStage;
    @Unique private boolean corrected;
    @Unique private double dragOrigin,mouseOrigin;
    @Unique private double chartField(Object chart,String key){
        try{
            var f=chart.getClass().getDeclaredField(key);
            f.setAccessible(true);
            return ((Number)f.get(chart)).doubleValue();
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    @Unique private void atlasFrame(Minecraft mc,Object chart){
        var screen=mc.gui.screen();
        int w=screen.width,h=screen.height;
        var left=new net.minecraft.client.input.MouseButtonInfo(1,0);
        var press=new net.minecraft.client.input.MouseButtonEvent(w/2+50,h/2,left);
        var drag=new net.minecraft.client.input.MouseButtonEvent(w/2+91,h/2-18,left);
        int top=chartField(chart,"slot")==0&&screen.getTitle().getString().contains("MIRV")?41:30;
        int step=(int)chartField(chart,"step");
        double x=chartField(chart,"x");
        if(buildPhase==5&&wideStage<2){
            if(wideStage==0){
                for(int i=0;i<5;i++)screen.mouseScrolled(w/2,h/2,0,-1);
            }else{
                if(step!=256||chartField(chart,"original")!=256)throw new AssertionError("Overview missing");
                if(chartField(chart,"detail")!=2){
                    if(chartField(chart,"detail")<0)throw new AssertionError("No seed terrain");
                    return;
                }
                Screenshot.grab(mc.gameDirectory,"panel-wide.png",mc.gameRenderer.mainRenderTarget(),1,c->{});
                var home=new net.minecraft.client.input.MouseButtonEvent(55,h-14,left);
                screen.mouseClicked(home,false);screen.mouseReleased(home);
            }
            wideStage++;
            start=mc.level.getGameTime()+30;
            return;
        }
        if(step!=((buildPhase==6||buildPhase==8)?4:8))throw new AssertionError("Scale "+step);
        String shot=switch(buildPhase){
            case 5->"before";case 6->"zoom";case 10->"pan";case 12->"map";default->null;
        };
        if(shot!=null)Screenshot.grab(mc.gameDirectory,"panel-"+shot+".png",mc.gameRenderer.mainRenderTarget(),1,c->{});
        switch(buildPhase){
            case 5,6 -> {
                if(buildPhase==5){
                    dragOrigin=x;
                    mc.mouseHandler.onMove(mc.getWindow().handle(),72,140,0,0);
                    mouseOrigin=mc.mouseHandler.getScaledXPos(mc.getWindow());
                }else if(x<=dragOrigin)throw new AssertionError("Zoom ignored pointer");
                if(!screen.mouseScrolled(press.x(),press.y(),0,buildPhase==5?1:-1))throw new AssertionError("Wheel ignored");
            }
            case 7,8 -> {
                if(Math.abs(x-dragOrigin)>1)throw new AssertionError("Zoom drift");
                var click=new net.minecraft.client.input.MouseButtonEvent(18,top+(buildPhase==7?12:31),left);
                screen.mouseClicked(click,false);screen.mouseReleased(click);
            }
            case 9 -> {
                if(Math.abs(mc.mouseHandler.getScaledXPos(mc.getWindow())-mouseOrigin)>2)throw new AssertionError("Pointer reset");
                dragOrigin=x;
                screen.mouseClicked(press,false);screen.mouseDragged(drag,41,-18);
            }
            case 10 -> {
                if(x>=dragOrigin||chartField(chart,"cx")>=dragOrigin)throw new AssertionError("No live drag refresh");
                screen.mouseReleased(drag);
            }
            case 11 -> {
                var gridClick=new net.minecraft.client.input.MouseButtonEvent(w-25,top+12,left);
                screen.mouseClicked(gridClick,false);screen.mouseReleased(gridClick);
                if(x>=dragOrigin)throw new AssertionError("Pan lost");
                screen.mouseClicked(press,false);screen.mouseReleased(press);
            }
            case 12 -> {
                var click=new net.minecraft.client.input.MouseButtonEvent(w-80,h-15,left);
                screen.mouseClicked(click,false);screen.mouseReleased(click);captures=2;
            }
        }
        buildPhase++;
        start=mc.level.getGameTime()+14;
    }
    @Unique private void panelFrame(Minecraft mc){
        if(mc.player==null||mc.level.getGameTime()<start||captures>=6)return;
        if(mc.gui.screen()==null){
            if(buildPhase==4){
                Screenshot.grab(mc.gameDirectory,"panel-mounted.png",mc.gameRenderer.mainRenderTarget(),1,c->{});
                buildPhase++;
            }
            if(buildPhase<2&&mc.player.getXRot()==45f){
                mc.gui.toastManager().clear();
                if(start==0){start=mc.level.getGameTime()+36;return;}
                Screenshot.grab(mc.gameDirectory,buildPhase==0?"panel-ring.png":"panel-built.png",mc.gameRenderer.mainRenderTarget(),1,c->{});
                buildPhase++;
                start=mc.level.getGameTime()+62;
            }
            return;
        }
        mc.gui.toastManager().clear();
        if(mc.player.containerMenu instanceof net.minecraft.world.inventory.ChestMenu menu){
            if(buildPhase==2){
                Screenshot.grab(mc.gameDirectory,"panel-loader.png",mc.gameRenderer.mainRenderTarget(),1,c->{});
                mc.gameMode.handleContainerInput(menu.containerId,54,0,net.minecraft.world.inventory.ContainerInput.QUICK_MOVE,mc.player);
                buildPhase++;
                start=mc.level.getGameTime()+14;
            }else if(buildPhase==3&&menu.getSlot(13).hasItem()){
                Screenshot.grab(mc.gameDirectory,"panel-loaded.png",mc.gameRenderer.mainRenderTarget(),1,c->{});
                buildPhase++;
                start=mc.level.getGameTime()+36;
            }
            return;
        }
        var screen=mc.gui.screen();
        int field=0;
        var queue=new java.util.ArrayDeque<net.minecraft.client.gui.components.events.GuiEventListener>(screen.children());
        while(!queue.isEmpty()){
            var widget=queue.remove();
            if(widget instanceof net.minecraft.client.gui.components.events.ContainerEventHandler group)
                queue.addAll(group.children());
            if(widget.getClass().getName().equals("ashfallfx.Atlas")){
                atlasFrame(mc,widget);return;
            }
            if(buildPhase>=5&&buildPhase<=11){
                if(widget instanceof net.minecraft.client.gui.components.FocusableTextWidget map&&map.getHeight()>75){
                    String info=map.getMessage().getString().split("blocks/cell")[0];
                    if(!info.endsWith((buildPhase==6?"4":"8")+" "))throw new AssertionError("Wrong zoom "+info);
                    if((buildPhase==9||buildPhase==11&&Boolean.getBoolean("fx.drag"))&&info.equals(lastChart))
                        throw new AssertionError("Map did not move");
                    lastChart=info;
                    if(buildPhase==6||buildPhase==9||buildPhase==11)
                        Screenshot.grab(mc.gameDirectory,"panel-"+(buildPhase==6?"zoom":buildPhase==9?"pan":"before")+".png",mc.gameRenderer.mainRenderTarget(),1,c->{});
                    if(buildPhase==8||buildPhase==10||buildPhase==11){
                        int x=map.getX()+map.getWidth()/2+63,y=map.getY()+map.getHeight()/2+9;
                        var left=new net.minecraft.client.input.MouseButtonInfo(1,0);
                        var press=new net.minecraft.client.input.MouseButtonEvent(x,y,left);
                        var release=buildPhase==10?new net.minecraft.client.input.MouseButtonEvent(x+36,y-9,left):press;
                        if(!screen.mouseClicked(press,false))throw new AssertionError("Map click rejected");
                        if(buildPhase==10)screen.mouseDragged(release,36,-9);
                        screen.mouseReleased(release);
                        buildPhase++;
                        start=mc.level.getGameTime()+14;
                        return;
                    }
                }
                String action=switch(buildPhase){
                    case 5->"Zoom in";case 6->"Zoom out";case 7->"Pan mode";case 9->"Mark mode";default->"";
                };
                if(widget instanceof net.minecraft.client.gui.components.AbstractButton b&&b.getMessage().getString().equals(action)){
                    var click=new net.minecraft.client.input.MouseButtonEvent(b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2,new net.minecraft.client.input.MouseButtonInfo(1,0));
                    if(!screen.mouseClicked(click,false)){
                        throw new AssertionError("Rejected "+action+" at "+click);
                    }
                    screen.mouseReleased(click);
                    buildPhase+=buildPhase==9&&!Boolean.getBoolean("fx.drag")?2:1;
                    start=mc.level.getGameTime()+14;
                    return;
                }
                continue;
            }
            if(widget instanceof net.minecraft.client.gui.components.EditBox retry&&captures==4&&!corrected){
                if(!retry.getValue().equals("1200 999 -480"))throw new AssertionError("Lost coordinates");
                Screenshot.grab(mc.gameDirectory,"panel-invalid.png",mc.gameRenderer.mainRenderTarget(),1,c->{});
                corrected=true;
                captures=2;
            }
            if(widget instanceof net.minecraft.client.gui.components.EditBox edit&&captures==2)
            {
                if(field==0&&edit.getValue().isBlank())throw new AssertionError("Missing map selection");
                edit.setValue(switch(field++){case 0->corrected?"1200 low -480":"1200 999 -480";case 1->"900 high -225";default->"775 agl:30 166";});
            }
            if(widget instanceof net.minecraft.client.gui.components.AbstractButton b&&
                b.getMessage().getString().equals(captures<2?"Coordinates":captures<4?"Review targets":"Confirm launch")){
                if(captures%2==1){
                    Screenshot.grab(mc.gameDirectory,captures==1?"panel-map.png":captures==3?"panel-targets.png":"panel-review.png",mc.gameRenderer.mainRenderTarget(),1,c->{});
                    mc.execute(()->b.onPress(new net.minecraft.client.input.KeyEvent(257,0,0,false)));
                }
                captures++;
                start=mc.level.getGameTime()+12;
                return;
            }
        }
    }
    @Unique private void spinFrame(Minecraft mc){
        if(mc.player==null||!(mc.player.containerMenu instanceof net.minecraft.world.inventory.ChestMenu menu)
            ||mc.gui.screen()==null||mc.gameMode==null)return;
        mc.gui.toastManager().clear();
        long tick=mc.level.getGameTime();
        if(start==0)start=tick+12;
        if(tick<start||captures>=8)return;
        if(captures==6&&!menu.getSlot(35).hasItem())return;
        if(captures==1||captures==2||captures==3||captures==7){
            mc.gameMode.handleContainerInput(menu.containerId,captures==7?35:35+captures,0,
                net.minecraft.world.inventory.ContainerInput.QUICK_MOVE,mc.player);
        }else if(captures!=5){
            String stage=captures==0?"idle":captures==4?"busy":"ready";
            Screenshot.grab(mc.gameDirectory,"spin-"+stage+".png",mc.gameRenderer.mainRenderTarget(),1,c->{});
        }
        start=tick+(captures==3?630:captures==4?575:12);
        captures++;
    }
    @Unique private void recipeFrame(){
        var mc=Minecraft.getInstance();
        if((Boolean.getBoolean("fx.preview")||Boolean.getBoolean("fx.drag"))&&new java.io.File(mc.gameDirectory,"finish.now").exists()){
            if(mc.level!=null&&mc.player!=null&&captures!=99){
                captures=99;
                start=0;
                mc.player.connection.getConnection().disconnect(net.minecraft.network.chat.Component.literal("Test complete"));
            }else if(mc.level==null&&mc.gui.overlay()==null&&++start>90)mc.stop();
            return;
        }
        if(new java.io.File(mc.gameDirectory,"finish.now").exists()){mc.stop();return;}
        if(Boolean.getBoolean("fx.panel")){panelFrame(mc);return;}
        if(Boolean.getBoolean("fx.spin")){spinFrame(mc);return;}
        boolean book=Boolean.getBoolean("fx.book");
        if(book&&mc.player!=null)mc.player.getRecipeBook().setOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING,true);
        if(mc.player==null||!(mc.player.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu menu)
            ||mc.gui.screen()==null||mc.gameMode==null)return;
        mc.gui.toastManager().clear();
        long tick=mc.level.getGameTime();
        if(tick<start)return;
        var pick=net.minecraft.world.inventory.ContainerInput.PICKUP;
        if(book)findRecipes(mc);
        if(book&&!menu.getSlot(19).hasItem()&&!menu.getSlot(0).hasItem()){
            var path=mc.gameDirectory.toPath().resolve("book.now");
            if(!java.nio.file.Files.exists(path))return;
            String target;
            try{target=java.nio.file.Files.readString(path);}catch(java.io.IOException ignored){return;}
            boolean preview=Boolean.getBoolean("fx.preview");
            if(preview&&target.equals(recipeId)&&captures==1){
                Screenshot.grab(mc.gameDirectory,"preview-"+target+".png",mc.gameRenderer.mainRenderTarget(),1,c->{});
                captures=2;
            }
            if(target.isBlank()||target.equals(recipeId))return;
            for(var collection:mc.player.getRecipeBook().getCollections())for(var entry:collection.getRecipes()){
                if(!(entry.display() instanceof net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay shape)
                    ||!(shape.result() instanceof net.minecraft.world.item.crafting.display.SlotDisplay.ItemStackSlotDisplay result))continue;
                var data=result.stack().create().get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                if(data==null||!target.equals(data.copyTag().getStringOr("ashfall",""))||collection.isCraftable(entry.id())==preview)continue;
                if(preview){recipeId=target;captures=1;}
                System.out.println("BOOK SELECT "+target+" "+entry.id());
                mc.gameMode.handlePlaceRecipe(menu.containerId,entry.id(),false);
                start=tick+(preview?18:5);
                return;
            }
            return;
        }
        if(!book&&!menu.getSlot(19).hasItem()&&menu.getCarried().isEmpty()){
            for(int i=0;i<9;i++)if(menu.getSlot(i+10).hasItem()){
                start=tick+3;
                mc.gameMode.handleContainerInput(menu.containerId,i+10,0,pick,mc.player);
                mc.gameMode.handleContainerInput(menu.containerId,i+1,0,pick,mc.player);
                return;
            }
        }
        var stack=mc.player.containerMenu.getSlot(0).getItem();
        var tag=stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if(tag==null)return;
        String id=tag.copyTag().getStringOr("ashfall","");
        if(!recipeId.equals(id)){recipeId=id;captures=0;}
        if(id.isEmpty())return;
        if(++captures==12)
            Screenshot.grab(mc.gameDirectory,"recipe-"+id+".png",mc.gameRenderer.mainRenderTarget(),1,c->{});
        if(captures==18){
            start=tick+3;
            if(id.equals("counter")){
                mc.gameMode.handleContainerInput(menu.containerId,0,0,net.minecraft.world.inventory.ContainerInput.QUICK_MOVE,mc.player);
            }else{
                mc.gameMode.handleContainerInput(menu.containerId,0,0,pick,mc.player);
                mc.gameMode.handleContainerInput(menu.containerId,19,0,pick,mc.player);
            }
        }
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
