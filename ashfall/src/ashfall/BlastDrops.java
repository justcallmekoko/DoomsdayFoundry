package ashfall;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;

// Server-thread only. Flush before returning to the game so no loot queue needs saving.
public final class BlastDrops {
    private static ServerLevel spilling;
    private static Map<Key,Pile> piles;
    private record Key(long section,ItemStack stack){
        public int hashCode(){return 31*Long.hashCode(section)+ItemStack.hashItemAndComponents(stack);}
        public boolean equals(Object obj){
            return obj instanceof Key k&&section==k.section&&ItemStack.isSameItemSameComponents(stack,k.stack);
        }
    }
    private record Pile(BlockPos pos,ItemStack stack){}
    static void begin(){piles=new HashMap<>();}
    static void flush(ServerLevel w){
        var batch=piles;
        piles=null;
        for(var pile:batch.values())Block.popResource(w,pile.pos,pile.stack);
    }
    static boolean enabled(ServerLevel w){
        return w.getGameRules().get(GameRules.BLOCK_DROPS);
    }
    static void collect(ServerLevel w,BlockPos pos,ItemStack stack){
        if(stack.isEmpty()||!enabled(w))return;
        int max=stack.getMaxStackSize();
        if(piles==null||max==1||stack.getCount()==max){
            Block.popResource(w,pos,stack);
            return;
        }
        var key=new Key(SectionPos.asLong(pos),stack);
        var pile=piles.get(key);
        if(pile!=null){
            int count=Math.min(max-pile.stack.getCount(),stack.getCount());
            pile.stack.grow(count);
            if(pile.stack.getCount()==max){
                // Emptying the incoming stack changes its item identity and hash.
                piles.remove(key);
                Block.popResource(w,pile.pos,pile.stack);
            }
            stack.shrink(count);
        }
        if(!stack.isEmpty())piles.put(key,new Pile(pos.immutable(),stack));
    }
    public static boolean protecting(Level w){return spilling==w;}
    static boolean remove(ServerLevel w,BlockPos q,BlockState s,int flags){
        return remove(w,q,s,flags,false);
    }
    static boolean remove(ServerLevel w,BlockPos q,BlockState s,int flags,boolean particles){
        if(s.isAir()||!w.getBlockState(q).equals(s))return false;
        var entity=s.hasBlockEntity()?w.getBlockEntity(q):null;
        boolean chest=entity instanceof ChestBlockEntity;
        boolean ore=s.is(Blocks.DEEPSLATE_EMERALD_ORE)&&Ashfall.state.deposits.contains(q.asLong());
        // Resolve loot while block entity data is still available (notably shulker boxes).
        List<ItemStack> loot=List.of();
        if(enabled(w)){
            if(ore)loot=List.of(Workshop.make("uranium"));
            else if(Shockwave.glass(s))loot=List.of(new ItemStack(s.getBlock()));
            else loot=Block.getDrops(s,w,q,entity,null,ItemStack.EMPTY);
        }
        var previous=spilling;
        if(chest||s.is(Blocks.BLAST_FURNACE)&&Ashfall.state.machines.contains(q.asLong()))spilling=w;
        try{
            // Vanilla spills the inventory once. Never copy it into the material batch.
            if(!(particles?w.destroyBlock(q,false):w.setBlock(q,s.getFluidState().createLegacyBlock(),flags)))return false;
        }finally{spilling=previous;}
        if(ore){
            Ashfall.state.deposits.remove(q.asLong());
            OreViews.mined(w,q);
            Ashfall.save();
        }
        for(var stack:loot){
            if(chest){
                var drop=new ItemEntity(w,q.getX()+.5,q.getY()+.5,q.getZ()+.5,stack);
                drop.setDefaultPickUpDelay();
                drop.setPermanentlyInvulnerable(true);
                w.addFreshEntity(drop);
            }else collect(w,q,stack);
        }
        return true;
    }
}
