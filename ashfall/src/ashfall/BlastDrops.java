package ashfall;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.item.Item;
import static ashfall.Ashfall.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;

// Server thread only. Keep inventory spills separate from ordinary material salvage.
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
    static boolean bulk;
    static void begin(){begin(false);}
    static void begin(boolean large){bulk=large;piles=new HashMap<>();}
    // Store only plain vanilla materials by registry name. Keep one count per
    // item and chunk, even across ticks. A component-bearing drop must stay intact.
    static final class Reserve {
        final String id;
        final long pos;
        int count;
        Reserve(String id,BlockPos q){this.id=id;pos=q.asLong();}
    }
    static final int MAX_CHUNKS=16384;
    static final int LIFETIME=6000;
    static final class Cache {
        long updated;
        List<Reserve> stacks=new ArrayList<>();
    }
    static void expire(long now){
        // The map follows last contribution order. Limit catch-up after a long gap.
        for(int i=0;i<64&&!state.debris.isEmpty();i++){
            if(now-state.debris.firstEntry().getValue().updated<LIFETIME)break;
            state.debris.pollFirstEntry();
            save();
        }
    }
    static boolean reserve(ServerLevel w,BlockPos pos,ItemStack stack){
        if(stack.getMaxStackSize()!=64||!stack.getComponentsPatch().isEmpty())return false;
        var key=BuiltInRegistries.ITEM.getKey(stack.getItem());
        if(!key.getNamespace().equals("minecraft"))return false;
        long chunk=ChunkPos.pack(pos);
        var cache=state.debris.get(chunk);
        if(cache==null||cache.updated!=w.getGameTime()){
            if(cache==null||w.getGameTime()-cache.updated>=LIFETIME)cache=new Cache();
            cache.updated=w.getGameTime();
            state.debris.putLast(chunk,cache);
            if(state.debris.size()>MAX_CHUNKS)state.debris.pollFirstEntry();
        }
        var list=cache.stacks;
        for(var r:list)if(r.id.equals(key.getPath())){
            r.count+=stack.getCount();
            return true;
        }
        var r=new Reserve(key.getPath(),pos);
        r.count=stack.getCount();
        list.add(r);
        return true;
    }
    // Spawn at most one standard stack per tick across the entire server.
    // Never issue a chunk ticket for loot. Interleave players and nearby chunks.
    static void release(ServerLevel w){
        expire(w.getGameTime());
        var players=w.players();
        if(state.debris.isEmpty()||players.isEmpty()||!enabled(w))return;
        int turn=state.debrisTurn++ & Integer.MAX_VALUE;
        var p=players.get(turn%players.size());
        if(p.isSpectator())return;
        var center=p.chunkPosition();
        for(int i=0;i<25;i++){
            int n=(turn/players.size()%25+i)%25;
            var c=new ChunkPos(center.x()+n%5-2,center.z()+n/5-2);
            if(releaseAt(w,c))return;
        }
    }
    static boolean releaseAt(ServerLevel w,ChunkPos c){
        var cache=state.debris.get(c.pack());
        if(cache==null||w.getGameTime()-cache.updated>=LIFETIME||!w.areEntitiesActuallyLoadedAndTicking(c))return false;
        var list=cache.stacks;
        var r=list.getLast();
        Item item=BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(r.id));
        if(item==null||item==net.minecraft.world.item.Items.AIR){
            list.addFirst(list.removeLast());
            return false;
        }
        var stack=new ItemStack(item,Math.min(64,r.count));
        var pos=BlockPos.of(r.pos);
        var drop=new ItemEntity(w,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,stack);
        drop.setDefaultPickUpDelay();
        int count=stack.getCount();
        if(!w.addFreshEntity(drop))return false;
        r.count-=count;
        if(r.count==0)list.removeLast();
        if(list.isEmpty())state.debris.remove(c.pack());
        save();
        return true;
    }
    static void flush(ServerLevel w){
        var batch=piles;
        piles=null;
        bulk=false;
        for(var pile:batch.values())Block.popResource(w,pile.pos,pile.stack);
    }
    static boolean enabled(ServerLevel w){
        return w.getGameRules().get(GameRules.BLOCK_DROPS);
    }
    static void collect(ServerLevel w,BlockPos pos,ItemStack stack){
        if(stack.isEmpty()||!enabled(w))return;
        if(bulk&&reserve(w,pos,stack)){save();return;}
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
