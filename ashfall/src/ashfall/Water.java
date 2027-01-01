package ashfall;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import static ashfall.Ashfall.*;
import static ashfall.Workshop.*;

public final class Water {
    private static final String TAG="df_water";
    private static final Set<Item> FISH=Set.of(Items.COD,Items.SALMON,Items.PUFFERFISH,Items.TROPICAL_FISH);
    private static BlockState loaded(ServerLevel w,BlockPos p){
        var chunk=w.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
        return chunk==null?Blocks.AIR.defaultBlockState():chunk.getBlockState(p);
    }
    static double sourceRate(ServerLevel w,BlockPos p,long now){
        return AshLayers.water(w,p,now)+Shelter.reading(w,Vec3.atCenterOf(p),now);
    }
    // Follow existing vanilla flow upstream on demand. Never load terrain or
    // let one source spread sideways through an entire still ocean.
    static double carried(ServerLevel w,BlockPos start,long now){
        if(state==null||w.dimension()!=net.minecraft.world.level.Level.OVERWORLD)return 0;
        var first=loaded(w,start);
        if(AshLayers.source(first))return AshLayers.water(w,start,now);
        if(!first.is(Blocks.WATER))return 0;
        var queue=new ArrayDeque<BlockPos>();
        var seen=new HashSet<Long>();
        queue.add(start.immutable());
        double max=0,field=Shelter.reading(w,Vec3.atCenterOf(start),now);
        while(!queue.isEmpty()&&seen.size()<128){
            var p=queue.removeFirst();
            if(!seen.add(p.asLong()))continue;
            var fluid=loaded(w,p).getFluidState();
            if(fluid.isSource()){
                double extra=Math.max(0,Shelter.reading(w,Vec3.atCenterOf(p),now)-field);
                max=Math.max(max,AshLayers.water(w,p,now)+extra);
                continue;
            }
            for(var dir:Direction.values()){
                if(dir==Direction.DOWN)continue;
                var q=p.relative(dir);
                var s=loaded(w,q);
                if(!s.getFluidState().is(net.minecraft.tags.FluidTags.WATER))continue;
                if(dir==Direction.UP||s.getFluidState().getAmount()>fluid.getAmount())queue.add(q);
            }
        }
        return max;
    }
    static double rate(ServerLevel w,BlockPos p,long now){
        return Shelter.reading(w,Vec3.atCenterOf(p),now)+carried(w,p,now);
    }
    // Farmland checks water up to four blocks away at soil height or one above.
    static double irrigation(ServerLevel w,BlockPos crop,long now){
        if(state==null||w.dimension()!=net.minecraft.world.level.Level.OVERWORLD
            ||(state.waterActivity.isEmpty()&&state.zones.isEmpty())
            ||!loaded(w,crop.below()).is(Blocks.FARMLAND))return 0;
        double max=0;
        for(var p:BlockPos.betweenClosed(crop.offset(-4,-1,-4),crop.offset(4,0,4))){
            if(!loaded(w,p).getFluidState().is(net.minecraft.tags.FluidTags.WATER))continue;
            if(!Effects.sight(w,Vec3.atCenterOf(p).add(0,crop.getY()-p.getY(),0),Vec3.atCenterOf(crop)))continue;
            max=Math.max(max,rate(w,p,now));
            if(max>=100*Effects.TRACE)break;
        }
        return max;
    }
    private static ItemStack unsafe(ItemStack stack,String name){
        var spoiled=make("tainted").copyWithCount(stack.getCount());
        spoiled.set(DataComponents.ITEM_MODEL,stack.get(DataComponents.ITEM_MODEL));
        spoiled.set(DataComponents.CUSTOM_NAME,Component.literal("§cIrradiated "+name+" • unsafe"));
        return spoiled;
    }
    public static List<ItemStack> harvest(BlockState block,ServerLevel w,BlockPos pos,List<ItemStack> drops){
        boolean fruit=block.is(Blocks.MELON)||block.is(Blocks.PUMPKIN);
        if(fruit){
            boolean dirty=false;
            for(var dir:Direction.Plane.HORIZONTAL){
                var stem=pos.relative(dir);
                var s=loaded(w,stem);
                if(s.getBlock() instanceof AttachedStemBlock&&s.getValue(HorizontalDirectionalBlock.FACING)==dir.getOpposite()
                    &&irrigation(w,stem,w.getGameTime())>Effects.TRACE)dirty=true;
            }
            if(!dirty)return drops;
        }else if(!(block.getBlock() instanceof CropBlock)||irrigation(w,pos,w.getGameTime())<=Effects.TRACE)return drops;
        var out=new ArrayList<ItemStack>();
        for(var item:drops)out.add(fruit||item.has(DataComponents.FOOD)||item.is(Items.WHEAT)?unsafe(item,"produce"):item);
        return out;
    }
    public static ItemStack catchItem(ServerLevel w,BlockPos hook,ItemStack stack){
        if(state==null||!FISH.contains(stack.getItem()))return stack;
        var p=loaded(w,hook).is(Blocks.WATER)?hook:hook.below();
        if(!loaded(w,p).is(Blocks.WATER)||rate(w,p,w.getGameTime())<=Effects.TRACE)return stack;
        return unsafe(stack,"fish");
    }
    public static boolean untreated(ItemStack stack){return stack.is(Items.WATER_BUCKET)&&sample(stack)!=0;}
    static long sample(ItemStack bucket){
        var tag=bucket.get(DataComponents.CUSTOM_DATA);
        return tag==null?0:tag.copyTag().getLongOr(TAG,0);
    }
    public static ItemStack scoop(ServerLevel w,BlockPos pos){
        if(state==null||w.dimension()!=net.minecraft.world.level.Level.OVERWORLD)return ItemStack.EMPTY;
        long now=w.getGameTime();
        double r=sourceRate(w,pos,now);
        if(r<=Effects.TRACE)return ItemStack.EMPTY;
        // Cap transported contamination at the strongest ash-water sample.
        // Keep the fraction between discrete densities by preserving its decay age.
        int density=(int)Math.ceil(Math.min(36,r*36/.00065));
        long age=Math.max(0,Math.round(AshLayers.HALF_LIFE*Math.log(density*.00065/36/r)/Math.log(2)));
        long value=((now-age)<<6)|density;
        var bucket=new ItemStack(Items.WATER_BUCKET);
        CustomData.update(DataComponents.CUSTOM_DATA,bucket,t->t.putLong(TAG,value));
        bucket.set(DataComponents.CUSTOM_NAME,Component.literal("§eUntreated water bucket"));
        return bucket;
    }
    public static void pour(ServerLevel w,BlockPos pos,ItemStack stack){
        long value=sample(stack),now=w.getGameTime();
        if(state==null||value==0||w.dimension()!=net.minecraft.world.level.Level.OVERWORLD
            ||!AshLayers.source(loaded(w,pos)))return;
        double r=AshLayers.activity(value,now);
        if(r>Effects.TRACE&&r>AshLayers.activity(AshLayers.waterSample(pos),now)){
            state.waterActivity.computeIfAbsent(AshLayers.tile(pos),k->new long[16])[AshLayers.slot(pos)]=value;
            save();
        }
    }
    static int purify(ServerPlayer p){
        var held=p.getMainHandItem();
        if(!held.is(Items.WATER_BUCKET)||sample(held)==0)return reply(p,"Hold an untreated water bucket.",false);
        if(!has(p,"purifier")||!pay(p,Map.of(Items.CHARCOAL,1)))
            return reply(p,"Carry a water purifier and one charcoal.",false);
        held.update(DataComponents.CUSTOM_DATA,CustomData.EMPTY,d->d.update(t->t.remove(TAG)));
        if(held.get(DataComponents.CUSTOM_DATA).isEmpty())held.remove(DataComponents.CUSTOM_DATA);
        held.remove(DataComponents.CUSTOM_NAME);
        return reply(p,"Water purified.",true);
    }
}
