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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import static ashfall.Ashfall.*;
import static ashfall.Workshop.*;

public final class LaunchPanel {
    static final String BUILD="Build a flat 3×3 ring of eight polished blackstone. Use the controller on the support inside the ring.";
    record Session(BlockPos pos,String kind,ItemStack held,long expires,String token,String[] plan){}
    static final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    static boolean registered(ServerLevel w,BlockPos q){
        return state.pads.contains(q.asLong())||q.equals(Sites.vault(w.getSeed(),q.getX()>>9,q.getZ()>>9));
    }
    public static void removed(ServerLevel w,BlockPos q){
        if(state==null||w.dimension()!=Level.OVERWORLD)return;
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
    static int open(ServerPlayer p,BlockPos q){
        return open(p,q,null);
    }
    private static int open(ServerPlayer p,BlockPos q,String[] previous){
        sessions.remove(p);
        var w=p.level();
        if(!Sites.pad(w,q))return reply(p,BUILD,false);
        if(Pulse.jammed(p,w.getGameTime()))return reply(p,"Electronics offline.",false);
        boolean site=Sites.loaded(w,q)&&q.equals(Sites.vault(w.getSeed(),q.getX()>>9,q.getZ()>>9));
        String kind=site?"site":id(p.getMainHandItem());
        var body=new ArrayList<DialogBody>();
        var fields=new ArrayList<Input>();
        var actions=new ArrayList<ActionButton>();
        body.add(line("§7Controller   §f"+q.toShortString()));
        if(!site&&!Set.of("missile","icbm","mirv").contains(kind)){
            body.add(line("§aPad complete"));
            body.add(line("Hold a missile, ICBM or MIRV in your main hand and right-click this controller to enter targets."));

        }else{
            String token=UUID.randomUUID().toString();
            sessions.put(p,new Session(q.immutable(),kind,p.getMainHandItem().copy(),w.getGameTime()+2400,token,null));
            body.add(line("§6"+(site?"Silo missile":label(kind))+"   §7Range   §f"+ranges.get(kind)+" blocks"));
            body.add(line("Enter X Y Z with spaces. Use a block height, agl:0–384, low, high or extreme for Y."));
            String template="/df panel "+token+" review";
            for(int i=1;i<=(kind.equals("mirv")?3:1);i++){
                String key="target"+i;
                int first=2+(i-1)*3;
                String initial=previous!=null&&previous.length>=first+3?
                    String.join(" ",Arrays.copyOfRange(previous,first,first+3)):"";
                fields.add(new Input(key,new TextInput(290,Component.literal("Target "+i+"    X Y Z"),true,initial,48,Optional.empty())));
                template+=" $("+key+")";
            }
            var parsed=ParsedTemplate.CODEC.parse(JsonOps.INSTANCE,new com.google.gson.JsonPrimitive(template)).getOrThrow();
            actions.add(button("Review targets",new CommandTemplate(parsed)));
            if(site)actions.add(button("Review salvage",command(token,"salvage")));
        }
        if(actions.isEmpty())actions.add(button("Close",null));
        p.openDialog(Holder.direct(new MultiActionDialog(page("Launch pad",body,fields),actions,
            fields.isEmpty()?Optional.empty():Optional.of(button("Cancel",null)),2)));
        return 1;
    }
    static int handle(ServerPlayer p,String[] a){
        var s=sessions.get(p);
        var w=p.level();
        if(a.length<3||s==null||!s.token.equals(a[1]))return reply(p,"Reopen the controller.",false);
        sessions.remove(p);
        var q=s.pos;
        if(p.isSpectator()||s.expires<w.getGameTime()||!q.closerToCenterThan(p.position(),6)
            ||!w.mayInteract(p,q)||!w.getWorldBorder().isWithinBounds(q)||!registered(w,q)||!Sites.pad(w,q)
            ||Pulse.jammed(p,w.getGameTime())||(!s.kind.equals("site")&&!ItemStack.matches(s.held,p.getMainHandItem())))
            return reply(p,"Check the controller and held item, then reopen the panel.",false);
        if(s.plan!=null){
            if(a.length==3&&a[2].equals("edit"))return open(p,q,s.plan);
            if(a.length!=3||!a[2].equals("confirm"))return 0;
            return launch(p,s.plan,q,false);
        }
        boolean salvage=a[2].equals("salvage")&&s.kind.equals("site");
        if(!salvage&&!a[2].equals("review"))return 0;
        var plan=salvage?new String[]{"salvage"}:Arrays.copyOfRange(a,1,a.length);
        if(!salvage){
            plan[0]="launch";
            plan[1]=s.kind;
        }
        if(launch(p,plan,q,true)==0)return 0;
        var lines=new ArrayList<DialogBody>();
        lines.add(line("Controller   "+q.toShortString()));
        if(salvage)lines.add(line("Dismantle the stored missile for parts?"));
        else{
            lines.add(line(s.kind.equals("site")?"Silo missile":label(s.kind)));
            for(int i=2;i<plan.length;i+=3)lines.add(line("Target "+(1+(i-2)/3)+"    "+String.join("  ",Arrays.copyOfRange(plan,i,i+3))));
            lines.add(line("§cLaunching consumes the missile and can destroy builds."));
        }
        String token=UUID.randomUUID().toString();
        sessions.put(p,new Session(q,s.kind,s.held,w.getGameTime()+1200,token,plan));
        p.openDialog(Holder.direct(new ConfirmationDialog(page(salvage?"Confirm salvage":"Review launch",lines,List.of()),
            button(salvage?"Salvage":"Confirm launch",command(token,"confirm")),button("Back",command(token,"edit")))));
        return 1;
    }
}
