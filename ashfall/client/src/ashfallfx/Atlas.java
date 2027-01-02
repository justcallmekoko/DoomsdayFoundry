package ashfallfx;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.*;

/** A local viewport over server-sampled map colors. No seed or chunk requests. */
public final class Atlas extends AbstractWidget {
    private final Minecraft mc=Minecraft.getInstance();
    private final Identifier[] textures=new Identifier[32];
    private int factor;
    public interface Host {boolean refreshAtlas(Dialog next);}
    private String token;
    private final String kind,title,config,loads,legend;
    private int cx,cz,original;
    private final int max,padX,padZ,slot,wave,ash;
    private final Integer markX,markZ;
    private int step,left,right,top,bottom;
    private double x,z,startX,startZ,downX,downY;
    private boolean held,moved,sent,streaming;
    private long lastFetch,detailAt;
    private String caption="";
    private int detail; // 0 preview, 1 requested, 2 surface, -1 unsupported
    public static boolean surface(Dialog dialog,net.minecraft.client.gui.screens.Screen current){
        if(!(dialog instanceof MultiActionDialog d)||d.common().body().size()!=1||
            !(d.common().body().getFirst() instanceof PlainMessage msg)||
            !(msg.contents().getContents() instanceof TranslatableContents t)||
            !t.getKey().equals("ashfallfx.surface.v1")||t.getArgs().length!=2)return false;
        // Consume late replies without reopening a closed map or repainting a newer view.
        if(current!=null)for(var widget:current.children()){
            if(!(widget instanceof Atlas atlas)||atlas.sent||!atlas.token.equals(arg(t.getArgs()[0])))continue;
            atlas.detail=-1;
            String encoded=arg(t.getArgs()[1]);
            if(encoded.length()==28672)try{
                atlas.upload(encoded);
                atlas.detail=2;
            }catch(IllegalArgumentException ignored){}
        }
        return true;
    }
    private static String arg(Object value){return value instanceof Component c?c.getString():value.toString();}
    private static boolean grid;
    private long update;
    private record Tool(int x,int y,int w,String label,String action){}
    private final List<Tool> tools=new ArrayList<>();

    public static Atlas read(Dialog dialog){
        if(!(dialog instanceof MultiActionDialog d)||d.common().body().size()!=1||
            !(d.common().body().getFirst() instanceof PlainMessage msg))return null;
        var parts=msg.contents().getSiblings();
        if(parts.isEmpty()||!(parts.getLast().getContents() instanceof TranslatableContents t)||
            !t.getKey().equals("ashfallfx.atlas.v1")||t.getArgs().length!=1)return null;
        try{
            var arg=t.getArgs()[0];
            String[] a=(arg instanceof Component c?c.getString():arg.toString()).split(" ",14);
            if(a.length!=14||!a[0].matches("[0-9a-f-]{36}")||a[13].length()!=28672)return null;
            var atlas=new Atlas(a,d.common().title().getString(),msg.contents().getString());
            if(parts.size()>1&&parts.get(parts.size()-2).getContents() instanceof TranslatableContents extra
                &&extra.getKey().equals("ashfallfx.surface.available")){
                atlas.detailAt=System.nanoTime()+450000000L;
                if(extra.getArgs().length==1)atlas.caption=arg(extra.getArgs()[0]);
            }
            return atlas;
        }catch(IllegalArgumentException|IndexOutOfBoundsException malformed){return null;}
    }
    private Atlas(String[] a,String name,String text){
        super(0,0,0,0,Component.literal("World map"));
        token=a[0];cx=Integer.parseInt(a[1]);cz=Integer.parseInt(a[2]);
        x=cx;z=cz;step=original=Integer.parseInt(a[3]);max=Integer.parseInt(a[4]);
        if(step<1||step>30000000||max<1||max>30000000)throw new IllegalArgumentException();
        padX=Integer.parseInt(a[5]);padZ=Integer.parseInt(a[6]);kind=a[7];slot=Integer.parseInt(a[8]);
        markX=a[9].equals("-")?null:Integer.valueOf(a[9]);
        markZ=a[10].equals("-")?null:Integer.valueOf(a[10]);
        title=name;
        var lines=text.lines().toList();
        config=kind.equals("empty")?"":lines.getFirst();
        loads=kind.equals("mirv")?lines.get(1):"";
        legend=lines.stream().filter(l->l.contains("Blast ")).findFirst().orElse("");
        wave=Integer.parseInt(a[11]);ash=Integer.parseInt(a[12]);
        upload(a[13]);
    }
    private void upload(String encoded){
        var bytes=Base64.getDecoder().decode(encoded);
        if(bytes.length!=224*96)throw new IllegalArgumentException();
        var maps=mc.getMapTextureManager();
        factor=original>=16?4:1;
        if(factor==4)bytes=MapContours.expand(bytes,224,96);
        for(int n=0;n<2*factor*factor;n++){
            var data=MapItemSavedData.createForClient((byte)0,false,Level.OVERWORLD);
            int offset=n/(2*factor)*96*224*factor+n%(2*factor)*112;
            for(int j=0;j<96;j++)System.arraycopy(bytes,offset+j*224*factor,data.colors,j*128,112);
            var id=new MapId(-2100000000+n);
            maps.update(id,data);
            textures[n]=maps.prepareMapTexture(id,data);
        }
    }
    public void layout(int w,int h){
        setRectangle(w,h,0,0);
        left=6;right=w-6;top=loads.isEmpty()?30:41;bottom=h-42;
        tools.clear();
        add(left+5,top+5,18,"+","in");add(left+5,top+24,18,"−","out");
        add(right-36,top+5,31,"Grid","grid");
        int u=left;
        u=add(u,h-23,36,"World","world");
        u=add(u,h-23,30,"Pad","home");
        if(!kind.equals("empty")){
            if(kind.equals("mirv"))u=add(u,h-23,52,"Target "+(slot+1),"next");
            if(kind.equals("site"))u=add(u,h-23,48,"Salvage","salvage");
            u=add(u,h-23,56,"Fit zones","fit");
            add(u,h-23,34,"Clear","clear");
            add(right-112,h-23,72,"Coordinates","entry");
        }else add(right-95,h-23,55,"Refresh","refresh");
        add(right-37,h-23,37,"Close","close");
    }
    private int add(int x,int y,int w,String label,String action){
        tools.add(new Tool(x,y,w,label,action));return x+w+2;
    }
    private Tool hit(double px,double py){
        for(var t:tools)if(px>=t.x&&px<t.x+t.w&&py>=t.y&&py<t.y+17)return t;
        return null;
    }
    private boolean inside(double px,double py){return px>=left&&px<right&&py>=top&&py<bottom;}
    private int mx(){return (left+right)/2;}
    private int my(){return (top+bottom)/2;}
    private double scale(){return Math.max((right-left)/31.0,(bottom-top)/13.0)/step;}
    private int worldX(double px){return (int)Math.round(x+(px-mx())/scale());}
    private int worldZ(double py){return (int)Math.round(z+(py-my())/scale());}
    private int sx(double wx){return (int)Math.round(mx()+(wx-x)*scale());}
    private int sy(double wz){return (int)Math.round(my()+(wz-z)*scale());}
    public boolean waiting(){return sent;}
    // Keep mouse capture while a long drag crosses the overscan margin.
    public boolean extend(Atlas next){
        if(!streaming)return false;
        streaming=false;
        sent=false;
        token=next.token;detailAt=next.detailAt;detail=0;
        cx=next.cx;cz=next.cz;original=next.original;
        factor=next.factor;
        System.arraycopy(next.textures,0,textures,0,textures.length);
        return true;
    }
    private void send(String action){
        if(sent||mc.getConnection()==null)return;
        sent=true;
        mc.getConnection().sendCommand("df panel "+token+" "+action);
    }
    private void zoom(boolean in,double px,double py){
        int next=in?Math.max(1,step/2):Math.min(max,step*2);
        if(next==step)return;
        double delta=(1-next/(double)step)/scale();
        x+=(px-mx())*delta;z+=(py-my())*delta;
        step=next;update=System.nanoTime()+125000000L;
    }
    @Override public boolean mouseScrolled(double px,double py,double dx,double dy){
        if(!inside(px,py)||dy==0)return false;
        if(!held&&!sent)zoom(dy>0,px,py);
        return true;
    }
    @Override public boolean isMouseOver(double px,double py){
        return !(px>=width-22&&py<23)&&super.isMouseOver(px,py);
    }
    @Override public void onClick(MouseButtonEvent e,boolean twice){
        if(!e.isLeftMouse())return;
        var t=hit(e.x(),e.y());
        if(t!=null&&t.action.equals("close")){mc.gui.screen().onClose();return;}
        if(sent)return;
        if(t!=null){
            switch(t.action){
                case "in","out" -> zoom(t.action.equals("in"),mx(),my());
                case "grid" -> grid=!grid;
                default -> send(t.action);
            }
        }else if(inside(e.x(),e.y())){
            held=true;moved=false;downX=e.x();downY=e.y();startX=x;startZ=z;
        }
    }
    @Override protected void onDrag(MouseButtonEvent e,double dx,double dy){
        if(!held)return;
        if(Math.hypot(e.x()-downX,e.y()-downY)>=2)moved=true;
        if(moved){
            x=startX-(e.x()-downX)/scale();
            z=startZ-(e.y()-downY)/scale();
        }
    }
    @Override public void onRelease(MouseButtonEvent e){
        if(!held)return;
        onDrag(e,0,0);held=false;
        if(moved)update=1;
        else if(inside(e.x(),e.y()))send((kind.equals("empty")?"view ":"mark ")+worldX(e.x())+" "+worldZ(e.y())+" "+step);
    }
    @Override protected void updateWidgetNarration(NarrationElementOutput out){defaultButtonNarrationText(out);}
    private void text(GuiGraphicsExtractor g,String s,int px,int py,int color){g.text(mc.font,s,px,py,color,false);}
    private void pin(GuiGraphicsExtractor g,int wx,int wz,int color){
        int px=sx(wx),py=sy(wz);
        g.fill(px-4,py-4,px+5,py+5,0xff101923);
        g.fill(px-3,py-3,px+4,py+4,color);
        g.fill(px-1,py-1,px+2,py+2,0xff101923);
    }
    private void zone(GuiGraphicsExtractor g,double center,double radiusX,double radiusZ,int fill,int edge){
        if(radiusX<=0||radiusZ<=0)return;
        for(int row=top;row<bottom;row++){
            double dy=(row-sy(markZ))/radiusZ;
            if(Math.abs(dy)>1)continue;
            double half=radiusX*Math.sqrt(1-dy*dy);
            int a=(int)Math.round(center-half),b=(int)Math.round(center+half);
            if(b<left||a>right)continue;
            g.fill(a,row,b+1,row+1,fill);
            g.fill(a,row,a+1,row+1,edge);
            g.fill(b,row,b+1,row+1,edge);
        }
    }
    @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g){
        if(held&&moved&&!sent&&System.nanoTime()-lastFetch>180000000L&&
            (Math.abs(x-cx)>step*2||Math.abs(z-cz)>step)){
            lastFetch=System.nanoTime();
            streaming=true;
            send("view "+Math.round(x)+" "+Math.round(z)+" "+step);
        }
        if(!held&&update!=0&&System.nanoTime()>=update)send("view "+Math.round(x)+" "+Math.round(z)+" "+step);
        if(detailAt>0&&detail==0&&!held&&!sent&&update==0&&System.nanoTime()>=detailAt&&mc.getConnection()!=null){
            detail=1;
            mc.getConnection().sendCommand("df panel "+token+" surface");
        }
        int px=g.mouseX(),py=g.mouseY();
        int white=0xffedf5fa,cyan=0xff50e5df;
        g.fill(0,0,width,height,0xff101b25);
        text(g,title,8,5,white);
        text(g,config,8,17,white);
        text(g,loads,8,28,white);
        text(g,"N ↑",right-45,7,cyan);
        String status=detail==2?"Surface":detail==1?"Mapping…":"Biomes";
        if(width>360)text(g,status,right-55-mc.font.width(status),7,0xffa8bfc9);
        g.fill(left-1,top-1,right+1,bottom+1,0xff425465);
        g.enableScissor(left,top,right,bottom);
        g.fill(left,top,right,bottom,0xff203341);
        double pitch=original/6.0;
        for(int row=0;row<factor;row++){
            int y0=sy(cz+(row*96/factor-48.5)*pitch),y1=sy(cz+((row+1)*96/factor-48.5)*pitch);
            for(int col=0;col<2*factor;col++){
                int x0=sx(cx+(col*112/factor-112.5)*pitch),x1=sx(cx+((col+1)*112/factor-112.5)*pitch);
                g.blit(textures[row*2*factor+col],x0,y0,x1,y1,0,.875f,0,.75f);
            }
        }
        int stride=1;
        while(stride*scale()<40)stride*=2;
        if(grid){
            for(int i=Math.floorDiv(worldX(left),stride)*stride;i<worldX(right);i+=stride)
                g.fill(sx(i),top,sx(i)+1,bottom,0x50101b25);
            for(int j=Math.floorDiv(worldZ(top),stride)*stride;j<worldZ(bottom);j+=stride)
                g.fill(left,sy(j),right,sy(j)+1,0x50101b25);
        }
        if(markX!=null){
            // Same eastward ellipse as the server's vanilla map.
            double r=ash*scale();
            zone(g,sx(markX)+.375*r,.625*r,.5*r,0x38ffad34,0xffffb74a);
            zone(g,sx(markX),wave*scale(),wave*scale(),0x58ff2020,0xffff4949);
        }
        pin(g,padX,padZ,cyan);
        if(markX!=null)pin(g,markX,markZ,0xffffd157);
        int len=(int)Math.round(stride*scale());
        g.fill(left+5,bottom-22,left+len+15,bottom-4,0xcf0c1720);
        g.fill(left+10,bottom-9,left+len+10,bottom-7,white);
        text(g,stride+" blk",left+10,bottom-20,white);
        if(!caption.isEmpty()){
            int tw=mc.font.width(caption);
            g.fill(mx()-tw/2-5,top+5,mx()+tw/2+5,top+22,0xef0c1720);
            text(g,caption,mx()-tw/2,top+10,white);
        }
        if(!legend.isEmpty()){
            int lx=right-10-mc.font.width(legend);
            g.fill(lx-4,bottom-20,right-5,bottom-5,0xe6101b25);
            text(g,legend,lx,bottom-16,white);
        }
        g.disableScissor();
        boolean hover=inside(px,py)&&hit(px,py)==null;
        text(g,"X "+worldX(hover?px:mx())+"   Z "+worldZ(hover?py:my()),left+2,bottom+6,cyan);
        String hint=held?"Panning":sent?"Updating…":"Scroll to zoom   •   Drag to pan"+(kind.equals("empty")?"":"   •   Click to mark");
        text(g,hint,right-2-mc.font.width(hint),bottom+6,white);
        for(var t:tools){
            boolean active=t==hit(px,py)||grid&&t.action.equals("grid");
            g.fill(t.x,t.y,t.x+t.w,t.y+17,active?cyan:t.action.equals("entry")?0xff20696c:0xff293d4c);
            text(g,t.label,t.x+(t.w-mc.font.width(t.label))/2,t.y+5,active?0xff101b25:white);
        }
    }
}
