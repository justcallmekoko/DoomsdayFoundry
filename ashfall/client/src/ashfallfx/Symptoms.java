package ashfallfx;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;

public final class Symptoms {
    private static final Identifier[] markers=new Identifier[6];
    static {
        for(int i=1;i<markers.length;i++)markers[i]=Identifier.fromNamespaceAndPath("ashfall","sickness_"+i);
    }
    public static int level(LivingEntity p){
        var hp=p.getAttribute(Attributes.MAX_HEALTH);
        if(hp!=null)for(int i=1;i<markers.length;i++)if(hp.hasModifier(markers[i]))return i;
        return 0;
    }
}
