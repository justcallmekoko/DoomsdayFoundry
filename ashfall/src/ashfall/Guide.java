package ashfall;

import net.minecraft.network.chat.*;
import net.minecraft.server.level.ServerPlayer;
import static ashfall.Workshop.*;

final class Guide {
    static Component action(String title,String command,boolean suggest){
        ClickEvent event=suggest?new ClickEvent.SuggestCommand("/ash "+command):new ClickEvent.RunCommand("/ash "+command);
        return Component.literal(" §b["+title+"]").withStyle(s->s.withClickEvent(event));
    }
    static int open(ServerPlayer p){
        p.sendSystemMessage(Component.literal("§6§lDOOMSDAY FOUNDRY   §7/   Overworld operations")
            .append(action("Dose","status",false)));
        p.sendSystemMessage(Component.literal("§fWorkshop").append(action("Recipes","recipe",false))
            .append(action("Deploy centrifuge","deploy centrifuge",true)).append(action("Build pad","recipe pad",false)));
        p.sendSystemMessage(Component.literal("§fU-235 • enter whole kg or all")
            .append(action("Warhead","craft warhead ",true)).append(action("Add to held","load ",true)));
        p.sendSystemMessage(Component.literal("§fScan").append(action("Uranium","scan ore",false))
            .append(action("Water","scan water",false)).append(action("Purify","purify",false)).append(action("Silo","scan site",false)));
        p.sendSystemMessage(Component.literal("§fSilo").append(action("Salvage","salvage",true))
            .append(action("Launch","launch site ",true)));
        p.sendSystemMessage(Component.literal("§fLaunch §7• X Y Z per target")
            .append(action("Missile","launch missile ",true)).append(action("ICBM","launch icbm ",true))
            .append(action("MIRV ×3","launch mirv ",true)));
        p.sendSystemMessage(Component.literal("§fY §7• exact Y or agl:N above surface (0–384)")
            .append(action("Heights by kg","heights ",true)));
        p.sendSystemMessage(Component.literal("§fPresets")
            .append(action("Low","launch missile X low Z",true))
            .append(action("High","launch missile X high Z",true))
            .append(action("Extreme","launch missile X extreme Z",true)));
        p.sendSystemMessage(Component.literal("§7Range in blocks • Missile "+Ashfall.ranges.get("missile")
            +" • ICBM / silo "+Ashfall.ranges.get("icbm")+" • MIRV "+Ashfall.ranges.get("mirv")+" per target"));
        p.sendSystemMessage(Component.literal("§c/ash arm confirm • 10 seconds"));
        return 1;
    }
    static int recipe(ServerPlayer p,String id){
        if(recipes.containsKey(id)){
            p.sendSystemMessage(Component.literal("§6"+describe(id)).append(action(id.equals("crystal")?"Spin / collect":"Craft","craft "+commandId(id),true)));
            if(Table.armor.containsKey(id)){
                var slots=Table.pattern(id);
                for(int row=0;row<3;row++){
                    var line=Component.literal("§7");
                    for(int col=0;col<3;col++){
                        var stack=slots.get(3*row+col);
                        if(col>0)line.append("  |  ");
                        if(stack.isEmpty())line.append("—");
                        else line.append(stack.getCount()+" × ").append(stack.getHoverName());
                    }
                    p.sendSystemMessage(line);
                }
            }
            if(id.equals("pad"))p.sendSystemMessage(Component.literal(LaunchPanel.BUILD+" Right-click the pad to load. Link a launch computer to fire."));
            if(id.equals("computer"))p.sendSystemMessage(Component.literal("Connect to one pad edge directly or by powered dust. Repeat every 15 dust. Right-click for the map."));
            if(id.equals("purifier"))p.sendSystemMessage(Component.literal("Combine the purifier, an untreated bucket and one charcoal at a table. The purifier stays in the grid."));
            if(id.equals("warhead"))p.sendSystemMessage(Component.literal("Use one to three canister slots. Add up to eight more at a time with a loose warhead."));
            if(id.equals("counter"))p.sendSystemMessage(Component.literal("Hold in either hand for local dose rate and personal dose. Units scale automatically."));
            if(id.equals("antirad"))p.sendSystemMessage(Component.literal("Removes up to 3 Sv. Wait 5 seconds between drinks. At 3.5 Sv or more, keep treating until below 3.5 Sv to resume healing."));
            p.sendSystemMessage(Component.literal(id.equals("crystal")?"§7Open the centrifuge and load the slots below the samples. Collect on the far right when the timer turns green.":
                Table.armor.containsKey(id)?"§7Match these rows at a crafting table.":"§7Use one slot per item. Extra items in a stack are for later crafts.").append(action("Back","recipe",false)));
        }else{
            p.sendSystemMessage(Component.literal("§6Select a recipe to view its cost"));
            var row=Component.empty();
            int i=0;
            for(String key:recipes.keySet()){
                row.append(action(label(key),"recipe "+commandId(key),false));
                if(++i%3==0){p.sendSystemMessage(row);row=Component.empty();}
            }
            if(i%3!=0)p.sendSystemMessage(row);
        }
        return 1;
    }
}
