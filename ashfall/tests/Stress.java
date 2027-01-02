package ashfall;

import carpet.*;
import carpet.patches.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static ashfall.Ashfall.*;

// Only the isolated stress runner registers this entry point.
public class Stress implements ModInitializer,CarpetExtension {
    final int duration=Integer.getInteger("stress.ticks",2000);
    final long[] gaps=new long[duration];
    int tick=-100,peakItems,peakChunks;
    long last;
    ServerPlayer player;
    public void onInitialize(){CarpetServer.manageExtension(this);}
    public void onTick(MinecraftServer s){
        var w=s.overworld();
        if(state==null||tick>duration)return;
        if(tick==-100){
            var profile=new GameProfile(UUID.randomUUID(),"Observer");
            var fake=EntityPlayerMPFake.respawnFake(s,w,profile,ClientInformation.createDefault());
            fake.fixStartingPosition=()->fake.snapTo(new Vec3(0,185,0),0,0);
            s.getPlayerList().placeNewPlayer(new FakeClientConnection(PacketFlow.SERVERBOUND),fake,CommonListenerCookie.createInitial(profile,false));
            fake.setGameMode(GameType.CREATIVE);
            fake.getAbilities().flying=true;
            player=fake;
        }
        // Wait for all three impact columns. Height queries on absent chunks return the world floor.
        if(tick<0){
            boolean loaded=true;
            for(int x=-256;x<=256;x+=256)
                loaded&=Effects.ready(w,new Point(x,0,0),w.getGameTime(),Charge.of(64).chunks());
            if(tick==-1&&!loaded)return;
        }
        long now=System.nanoTime();
        if(tick>0)gaps[tick-1]=now-last;
        last=now;
        if(tick>=0&&tick<=40&&tick%20==0){
            int x=(tick/20-1)*256;
            var point=new Point(x,Airburst.surface(w,new Point(x,0,0))+16,0);
            if(point.y()<=w.getMinY()+16)throw new AssertionError("Missing impact surface");
            new Blast(point,64).strike(w);
            save();
            System.out.println("STRESS burst "+point+" radius "+state.scars.getLast().radius);
        }
        if(tick>0&&tick%200==0&&tick<duration){
            player.teleportTo(w,(tick/200%3-1)*256,185,tick%400==0?0:160,Set.of(),0,0,true);
        }
        if(tick>=0&&(tick%100==0||tick==duration)){
            int items=0;
            for(var e:w.getAllEntities())if(e instanceof ItemEntity)items++;
            int chunks=w.getChunkSource().getLoadedChunksCount();
            peakChunks=Math.max(peakChunks,chunks);
            peakItems=Math.max(peakItems,items);
            System.out.printf(Locale.ROOT,"STRESS tick=%d mspt=%.1f chunks=%d items=%d heapMiB=%d craters=%d waves=%d progress=%s%n",
                tick,s.getAverageTickTimeNanos()/1e6,chunks,items,(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())>>20,
                state.blasts.size(),state.waves.size(),state.scars.stream().map(a->a.chunk).toList());
        }
        if(tick==2000||tick==duration){
            long[] window=Arrays.copyOf(gaps,tick);
            Arrays.sort(window);
            System.out.printf(Locale.ROOT,"STRESS window=%d TPS=%.2f p95IntervalMs=%.1f maxIntervalMs=%.1f peakItems=%d peakChunks=%d%n",
                tick,tick*1e9/Arrays.stream(window).sum(),window[tick*95/100]/1e6,window[tick-1]/1e6,peakItems,peakChunks);
            long bytes=data.parts().stream().mapToLong(String::length).sum();
            System.out.printf("STRESS queues debrisChunks=%d deferredChunks=%d saveChars=%d blockTicks=%d fluidTicks=%d%n",
                state.debris.size(),state.deferred.size(),bytes,w.getBlockTicks().count(),w.getFluidTicks().count());
            if(state.debris.size()>BlastDrops.MAX_CHUNKS||state.deferred.size()>170000||bytes>128L*1024*1024)
                throw new AssertionError("Queue or save limit exceeded");
        }
        if(tick==duration){
            if(state.zones.size()!=3||state.scars.stream().anyMatch(a->a.chunk==0)||!state.blasts.isEmpty())
                throw new AssertionError("Jobs stalled or missing");
            System.out.println("PROBE COMPLETE stress");
        }
        tick++;
    }
}
