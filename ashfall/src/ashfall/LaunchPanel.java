package ashfall;

import com.mojang.serialization.JsonOps;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.action.*;
import net.minecraft.server.dialog.body.*;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import static ashfall.Ashfall.*;
import static ashfall.Workshop.*;

public final class LaunchPanel {
    static final String BUILD="Build a flat 3×3 ring of eight polished blackstone. Use the controller on the support inside the ring.";
    static final class Session {
        final BlockPos pos,computer;
        final String kind;
        final long revision,expires;
        final String[] targets;
        final long[] loads;
        final String summary;
        volatile String token;
        String detailRequest;
        int index;
        boolean pan;
        WorldChart chart;
        String[] plan;
        Session(ServerLevel w,BlockPos pos,BlockPos computer,String kind){
            this.pos=pos.immutable();
            this.computer=computer.immutable();
            this.kind=kind;
            pan=kind.isEmpty();
            revision=Launcher.at(w,pos).revision;
            expires=w.getGameTime()+6000;
            targets=new String[kind.equals("mirv")?3:1];
            Arrays.fill(targets,"");
            chart=new WorldChart(pos.getX(),pos.getZ(),8);
            loads=new long[kind.isEmpty()?0:targets.length];
            var item=Launcher.at(w,pos).getItem(0);
            var total=java.math.BigInteger.ZERO;
            for(int i=0;i<loads.length;i++){
                loads[i]=payload(kind,item,i);
                total=total.add(java.math.BigInteger.valueOf(loads[i]));
            }
            summary=kind.isEmpty()?"":String.format(Locale.US,
                "§fMax range §b%,d blocks    §fPayload §6%,d kg U-235",ranges.get(kind),total);
        }
        String title(){
            if(kind.isEmpty())return "Empty pad";
            String type=switch(kind){
                case "site" -> "Silo missile";
                case "missile" -> "Standard missile";
                default -> label(kind);
            };
            return type+"   §7•   §f"+(loads.length==1?"1 warhead":loads.length+" warheads");
        }
        String configuration(){
            if(loads.length<2)return summary;
            var row=new StringJoiner("    ");
            for(int i=0;i<loads.length;i++)
                row.add((i==index?"§e":"§f")+"Target "+(i+1)+" §f"+loads[i]+" kg");
            return summary+"\n"+row;
        }
        void rotate(){token=UUID.randomUUID().toString();}
        WorldChart.Estimate estimate(ServerLevel w,int n){
            if(targets[n].isBlank())return null;
            var a=targets[n].split(" ");
            return WorldChart.estimate(w,Integer.parseInt(a[0]),a[1],Integer.parseInt(a[2]),
                loads[n]);
        }
    }
    static final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    static boolean registered(ServerLevel w,BlockPos q){
        return state.pads.contains(q.asLong())||q.equals(Sites.vault(w.getSeed(),q.getX()>>9,q.getZ()>>9));
    }
    public static void removed(ServerLevel w,BlockPos q){
        if(state==null||w.dimension()!=Level.OVERWORLD)return;
        if(state.mounted.containsKey(q.asLong())){
            var item=Launcher.at(w,q).take();
            net.minecraft.world.Containers.dropItemStack(w,q.getX(),q.getY(),q.getZ(),item);
        }
        state.mounts.remove(q.asLong());
        if(state.pads.remove(q.asLong()))save();
        sessions.values().removeIf(s->s.pos.equals(q));
    }
    static CommonDialogData page(String title,List<DialogBody> body,List<Input> fields){
        return new CommonDialogData(Component.literal(title),Optional.empty(),true,false,DialogAction.CLOSE,body,fields);
    }
    static PlainMessage line(String text){return new PlainMessage(Component.literal(text),330);}
    static ActionButton button(String title,Action action){
        return new ActionButton(new CommonButtonData(Component.literal(title),145),Optional.ofNullable(action));
    }
    static StaticAction command(String token,String verb){
        return new StaticAction(new ClickEvent.RunCommand("/df panel "+token+" "+verb));
    }
    public static void unplug(ServerLevel w,BlockPos q){
        if(state==null||w.dimension()!=Level.OVERWORLD)return;
        if(state.computers.remove(q.asLong()))save();
        sessions.values().removeIf(s->s.computer.equals(q));
    }
    static int open(ServerPlayer p,BlockPos computer){
        sessions.remove(p);
        var w=p.level();
        if(Pulse.jammed(p,w.getGameTime()))return reply(p,"Electronics offline.",false);
        var q=PadLink.find(w,computer);
        if(!PadLink.valid(p,computer,q)){
            p.openDialog(Holder.direct(new MultiActionDialog(page("Launch computer",List.of(
                line("§cNo unique pad connection"),line("Touch one complete frame or run powered redstone dust to its edge. Use a repeater after 15 dust. Check direction and loaded chunks.")),List.of()),
                List.of(button("Close",null)),Optional.empty(),1)));
            return 0;
        }
        String kind=Sites.loaded(w,q)?"site":id(Launcher.at(w,q).getItem(0));
        var s=new Session(w,q,computer,kind);
        sessions.put(p,s);
        return map(p,s);
    }
    static ActionButton control(Session s,String label,String verb){
        return new ActionButton(new CommonButtonData(Component.literal(label),76),Optional.of(command(s.token,verb)));
    }
    static void link(MutableComponent row,Session s,String name,String action){
        row.append(Component.literal("["+name+"]").withStyle(style->style.withColor(0xffce6a)
            .withClickEvent(new ClickEvent.RunCommand("/df panel "+s.token+" "+action)))).append(" ");
    }
    static int map(ServerPlayer p,Session s){
        s.rotate();
        s.plan=null;
        var w=p.level();
        var target=s.estimate(w,s.index);
        String selection="";
        if(target!=null){
            var at=new BlockPos(target.x(),64,target.z());
            double distance=new Point(s.pos).range(new Point(at));
            var issue=targetProblem(p,at,distance,ranges.get(s.kind),Charge.of(s.loads[s.index]).margin());
            selection=issue==null?String.format(Locale.US,"Target %d   •   %,d blocks from pad",s.index+1,Math.round(distance)):
                "§c"+issue;
        }
        var body=new ArrayList<DialogBody>();
        var header=Component.literal((s.kind.isEmpty()?"":s.configuration()+"\n")
            +"§bCenter "+s.chart.x()+", "+s.chart.z()+"    §f"+s.chart.step()+" blocks/cell    ↑ N\n");
        link(header,s,"World","world");
        link(header,s,"Pad","home");
        if(!s.kind.isEmpty()){
            if(s.targets.length>1)link(header,s,"Target "+(s.index+1),"next");
            link(header,s,"Fit zones","fit");
            link(header,s,"Clear","clear");
        }
        if(s.kind.equals("site"))link(header,s,"Salvage","salvage");
        header.append("\n");
        header.append(s.chart.draw(w,s.pos,target,s.token,s.pan)).append("\n");
        if(target!=null)header.append(target.legend()+"\n");
        String hint=s.pan?"Click to pan":"Click to mark";
        header.append(Component.translatableWithFallback("ashfallfx.chart.navigation",hint+"   •   Cyan marks the pad   •   Hover for coordinates",hint));
        // Empty fallback keeps the extra map layer invisible to vanilla clients.
        var c=s.chart;
        String layer=String.join(" ",s.token,""+c.x(),""+c.z(),""+c.step(),""+WorldChart.world(w).step(),
            ""+s.pos.getX(),""+s.pos.getZ(),s.kind.isEmpty()?"empty":s.kind,""+s.index,
            target==null?"-":""+target.x(),target==null?"-":""+target.z(),
            target==null?"0":""+target.wave(),target==null?"0":""+target.ash());
        var actions=new ArrayList<ActionButton>();
        actions.add(control(s,"Zoom in","in"));
        actions.add(control(s,"Zoom out","out"));
        if(!s.kind.isEmpty()){
            actions.add(control(s,s.pan?"Mark mode":"Pan mode","mode"));
            actions.add(control(s,"Coordinates","entry"));
        }else actions.add(control(s,"Refresh","refresh"));
        var request=s.token;
        var caption=selection;
        c.raster(w).whenCompleteAsync((pixels,failure)->{
            // A newer view or a closed session supersedes the outstanding request.
            if(p.hasDisconnected()||p.level()!=w||sessions.get(p)!=s||!request.equals(s.token))return;
            if(failure==null)header.append(Component.translatableWithFallback("ashfallfx.surface.available","",caption));
            if(failure==null)header.append(Component.translatableWithFallback("ashfallfx.atlas.v1","",layer+" "+pixels));
            body.add(line(header));
            p.openDialog(Holder.direct(new MultiActionDialog(page("§aLinked   §f"+s.title(),body,List.of()),actions,
                Optional.of(button("Close",null)),4)));
        },w.getServer());
        return 1;
    }
    static PlainMessage line(Component c){return new PlainMessage(c,360);}
    static int entry(ServerPlayer p,Session s){
        return entry(p,s,s.targets,"");
    }
    static int entry(ServerPlayer p,Session s,String[] draft,String error){
        s.rotate();
        s.plan=null;
        var fields=new ArrayList<Input>();
        String template="/df panel "+s.token+" review";
        for(int i=0;i<s.targets.length;i++){
            String key="target"+i;
            fields.add(new Input(key,new TextInput(290,Component.literal("Target "+(i+1)+"    •    "+s.loads[i]+" kg    •    X   Altitude   Z"),true,draft[i],48,Optional.empty())));
            template+=" $("+key+")";
        }
        var parsed=ParsedTemplate.CODEC.parse(JsonOps.INSTANCE,new com.google.gson.JsonPrimitive(template)).getOrThrow();
        p.openDialog(Holder.direct(new MultiActionDialog(page(s.title(),List.of(
            line((error.isEmpty()?"":"§c"+error+"\n")+"§bPad "+s.pos.toShortString()+"\n"+s.summary),
            line("Altitude accepts exact Y, agl:0 through agl:384, low, high or extreme.")),fields),
            List.of(button("Review targets",new CommandTemplate(parsed)),button("Map",command(s.token,"map"))),
            Optional.of(button("Cancel",null)),2)));
        return 1;
    }
    static int handle(ServerPlayer p,String[] a){
        var s=sessions.get(p);
        var w=p.level();
        if(a.length==3&&a[2].equals("surface")){
            if(s==null||!s.token.equals(a[1])||s.token.equals(s.detailRequest)||s.plan!=null||
                s.expires<w.getGameTime()||!PadLink.valid(p,s.computer,s.pos))return 0;
            String token=s.detailRequest=s.token;
            s.chart.raster(w,()->token.equals(s.token)).whenCompleteAsync((pixels,error)->{
                if(p.hasDisconnected()||p.level()!=w||sessions.get(p)!=s||!token.equals(s.token))return;
                var layer=Component.translatableWithFallback("ashfallfx.surface.v1","",token,error==null?pixels:"");
                p.openDialog(Holder.direct(new MultiActionDialog(page("Terrain",List.of(line(layer)),List.of()),
                    List.of(button("Close",null)),Optional.empty(),1)));
            },w.getServer());
            return 1;
        }
        if(a.length<3||s==null||!s.token.equals(a[1]))return reply(p,"Reopen the computer.",false);
        sessions.remove(p);
        var q=s.pos;
        if(p.isSpectator()||s.expires<w.getGameTime()||!PadLink.valid(p,s.computer,q)
            ||Pulse.jammed(p,w.getGameTime())||s.revision!=Launcher.at(w,q).revision
            ||s.kind.equals("site")!=Sites.loaded(w,q))
            return reply(p,"Connection or load changed. Reopen the computer.",false);
        if(s.plan!=null&&a[2].equals("confirm")&&a.length==3)
            return launch(p,s.plan,q,s.computer,false);
        sessions.put(p,s);
        if(s.kind.isEmpty()&&Set.of("review","salvage","entry","edit").contains(a[2]))return 0;
        switch(a[2]){
            case "view","mark" -> {
                if(a.length!=6)return 0;
                try{
                    int x=Integer.parseInt(a[3]),z=Integer.parseInt(a[4]),step=Integer.parseInt(a[5]);
                    if(step<1||step>WorldChart.world(w).step()||!w.getWorldBorder().isWithinBounds(new BlockPos(x,64,z)))break;
                    if(a[2].equals("mark")&&!s.kind.isEmpty()){
                        String old=s.targets[s.index];
                        s.targets[s.index]=x+" "+(old.isBlank()?"low":old.split(" ")[1])+" "+z;
                    }
                    s.chart=new WorldChart(x,z,step);
                }catch(NumberFormatException bad){return 0;}
            }
            case "in" -> s.chart=s.chart.zoom(true,w);
            case "out" -> s.chart=s.chart.zoom(false,w);
            case "world" -> s.chart=WorldChart.world(w);
            case "home" -> s.chart=new WorldChart(q.getX(),q.getZ(),8);
            case "clear" -> s.targets[s.index]="";
            case "next" -> {
                s.index=(s.index+1)%s.targets.length;
                var selected=s.estimate(w,s.index);
                if(selected!=null)s.chart=new WorldChart(selected.x(),selected.z(),s.chart.step());
            }
            case "fit" -> {var zone=s.estimate(w,s.index);if(zone!=null)s.chart=zone.fit();}
            case "mode" -> {if(!s.kind.isEmpty())s.pan=!s.pan;}
            case "pan","pick" -> {
                if(a.length!=5)return 0;
                try{
                    var next=s.chart.pick(Integer.parseInt(a[3]),Integer.parseInt(a[4]));
                    if(w.getWorldBorder().isWithinBounds(new BlockPos(next.x(),64,next.z()))){
                        if(!s.pan&&a[2].equals("pick")){
                            String previous=s.targets[s.index];
                            String y=previous.isBlank()?"low":previous.split(" ")[1];
                            s.targets[s.index]=next.x()+" "+y+" "+next.z();
                        }
                        s.chart=next;
                    }
                }catch(IllegalArgumentException bad){return 0;}
            }
            case "entry","edit" -> {return entry(p,s);}
            case "refresh" -> {return open(p,s.computer);}
            case "map" -> {}
            case "review","salvage" -> {return review(p,s,a);}
            default -> {return 0;}
        }
        return map(p,s);
    }
    static int review(ServerPlayer p,Session s,String[] a){
        var w=p.level();
        boolean salvage=a[2].equals("salvage");
        if(salvage&&!s.kind.equals("site"))return 0;
        String[] plan=salvage?new String[]{"salvage"}:Arrays.copyOfRange(a,1,a.length);
        if(!salvage){plan[0]="launch";plan[1]=s.kind;}
        var error=new StringBuilder();
        if(launch(p,plan,s.pos,s.computer,true,error::append)==0){
            if(error.isEmpty()){sessions.remove(p);return 0;}
            String[] draft=s.targets.clone();
            for(int i=0;i<draft.length;i++){
                int j=2+3*i;
                String input=String.join(" ",Arrays.copyOfRange(plan,j,j+3));
                if(input.length()<=48)draft[i]=input;
            }
            entry(p,s,draft,error.toString());
            return 0;
        }
        var lines=new ArrayList<DialogBody>();
        if(salvage)lines.add(line(s.summary+"\nDismantle the stored missile for parts?"));
        else{
            for(int i=0;i<s.targets.length;i++){
                int j=2+i*3;
                s.targets[i]=String.join(" ",Arrays.copyOfRange(plan,j,j+3));
            }
            var zone=s.estimate(w,s.index);
            var summary=Component.literal(s.summary+"\n");
            for(int i=0;i<s.targets.length;i++){
                var preview=i==s.index?zone:s.estimate(w,i);
                summary.append((i==s.index?"§e▶ ":"§f")+(i+1)+" • "+s.loads[i]+" kg   "+s.targets[i]
                    +"   §cBlast "+preview.wave()+"   §6Ash east → "+preview.ash()+" blocks"
                    +(preview.approximate()?" §7(est. Y 64)":"")+"\n");
            }
            lines.add(line(summary.append(zone.fit().draw(w,s.pos,zone,null,false))));
        }
        s.rotate();
        s.plan=plan;
        p.openDialog(Holder.direct(new ConfirmationDialog(page((salvage?"Salvage   ":"Review   ")+s.title(),lines,List.of()),
            button(salvage?"Salvage":"Confirm launch",command(s.token,"confirm")),button("Back",command(s.token,"edit")))));
        return 1;
    }
}
