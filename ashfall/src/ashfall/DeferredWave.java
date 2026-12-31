package ashfall;

import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import static ashfall.Ashfall.*;

// Waiting for a chunk must not keep the live wave or its entity hit list alive.
// Store a section cursor for unseen terrain, exact positions for known hits.
final class DeferredWave {
    final Point origin;
    final int radius;
    final long born;
    int section;
    ArrayDeque<Long> blocks;
    transient long retry;
    private DeferredWave(Scour scan,int section){
        origin=scan.origin;
        radius=scan.radius;
        born=scan.born;
        this.section=section;
    }
    static DeferredWave defer(Scour scan,ChunkPos pos,int section){
        long key=pos.pack();
        var jobs=state.deferred.computeIfAbsent(key,k->new ArrayDeque<>());
        state.ready.add(key);
        for(var job:jobs){
            if(job.born==scan.born&&job.radius==scan.radius&&job.origin.equals(scan.origin)){
                if(section>=0)job.section=section;
                return job;
            }
        }
        var job=new DeferredWave(scan,section);
        jobs.add(job);
        return job;
    }
    ArrayDeque<Long> pending(){
        if(blocks==null)blocks=new ArrayDeque<>();
        return blocks;
    }
    // Only request missing cover once the target has loaded independently.
    // Follow the same samples as the cover check, including diagonal crossings.
    void warmCover(ServerLevel w,BlockPos q){
        var from=origin.center();
        var ray=net.minecraft.world.phys.Vec3.atCenterOf(q).subtract(from);
        int steps=(int)Math.ceil(ray.length());
        ChunkPos last=null;
        for(int i=1;i<steps;i++){
            var pos=ChunkPos.containing(BlockPos.containing(from.add(ray.scale((double)i/steps))));
            if(pos.equals(last))continue;
            last=pos;
            w.getChunkSource().addTicketWithRadius(Effects.LOAD,pos,0);
        }
    }
    static boolean tick(ServerLevel w,long now){
        long deadline=System.nanoTime()+1000000L;
        int[] effects={0};
        boolean changed=false;
        int count=Math.min(128,state.ready.size());
        while(count-->0&&System.nanoTime()<deadline){
            long key=state.ready.removeFirst();
            var pos=ChunkPos.unpack(key);
            var chunk=w.getChunkSource().getChunkNow(pos.x(),pos.z());
            if(chunk==null)continue; // WaveLoad wakes this key when it becomes accessible.
            var jobs=state.deferred.get(key);
            if(!w.getWorldBorder().isWithinBounds(pos)){
                state.deferred.remove(key);
                changed=true;
                continue;
            }
            var job=jobs.getFirst();
            if(now<job.retry){
                jobs.addLast(jobs.removeFirst());
                state.ready.add(key);
                continue;
            }
            changed=true;
            while(job.section>=0&&job.section<chunk.getSections().length&&
                    (job.blocks==null||job.blocks.isEmpty())&&System.nanoTime()<deadline){
                Shockwave.candidates(chunk,pos,job.section++,job.origin.pos(),job.radius,
                    (q,d)->job.pending().add(q.asLong()));
            }
            if(job.section>=chunk.getSections().length)job.section=-1;
            double front=Math.max(0,now-job.born)*Shockwave.SPEED;
            int budget=job.blocks==null?0:Math.min(128,job.blocks.size());
            while(job.blocks!=null&&!job.blocks.isEmpty()&&budget-->0&&System.nanoTime()<deadline){
                var q=BlockPos.of(job.blocks.getFirst());
                if(job.origin.pos().distSqr(q)>front*front){
                    job.blocks.addLast(job.blocks.removeFirst());
                    continue;
                }
                if(!Shockwave.strike(w,job.origin,job.radius,q,effects)){
                    job.warmCover(w,q);
                    job.retry=now+10;
                    jobs.addLast(jobs.removeFirst());
                    state.ready.add(key);
                    return true;
                }
                job.blocks.removeFirst();
            }
            if(job.section<0&&(job.blocks==null||job.blocks.isEmpty()))jobs.removeFirst();
            else jobs.addLast(jobs.removeFirst());
            if(jobs.isEmpty())state.deferred.remove(key);
            else state.ready.add(key);
        }
        return changed;
    }
}
