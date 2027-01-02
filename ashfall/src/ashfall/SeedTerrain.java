package ashfall;

import java.util.Base64;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.material.MapColor;
import static net.minecraft.world.level.material.MapColor.Brightness.*;

// Only immutable generator inputs and the server-thread snapshot cross into this pool.
final class SeedTerrain {
    private static final int WORKERS=4;
    private static final Executor POOL=Executors.newFixedThreadPool(WORKERS,
        Thread.ofPlatform().daemon().name("Foundry terrain ",0).factory());

    static CompletableFuture<String> render(ServerLevel level,WorldChart view,byte[] pixels,
                                            boolean[] remote,BooleanSupplier current){
        var chunks=level.getChunkSource();
        if(!(chunks.getGenerator() instanceof NoiseBasedChunkGenerator gen))
            return CompletableFuture.completedFuture("");
        var state=chunks.randomState();
        long salt=BiomeManager.obfuscateSeed(level.getSeed());
        var bounds=LevelHeightAccessor.create(level.getMinY(),level.getHeight());
        var jobs=new CompletableFuture<?>[WORKERS];
        for(int n=0;n<WORKERS;n++){
            int first=n;
            var biomes=new BiomeManager(gen.getBiomeSource().createUncachedResolver(state),salt);
            jobs[n]=CompletableFuture.runAsync(()->{
                for(int i=first;i<224;i+=WORKERS){
                    int x=view.x()+(int)Math.round((i-112)*view.step()/6.0);
                    int previous=Integer.MIN_VALUE,lastZ=Integer.MIN_VALUE;
                    byte prior=0;
                    for(int j=0;j<96;j++){
                        int k=j*224+i;
                        if(!remote[k]){previous=Integer.MIN_VALUE;continue;}
                        if(!current.getAsBoolean())return;
                        int z=view.z()+(int)Math.round((j-48)*view.step()/6.0);
                        if(z==lastZ){pixels[k]=prior;continue;}
                        var column=gen.getBaseColumn(x,z,bounds,state);
                        int y=column.topBlockY();
                        if(y<bounds.getMinY())continue;
                        int depth=y-column.findTopSolidBlockY();
                        int rise=previous==Integer.MIN_VALUE?0:y-previous;
                        var key=biomes.getBiome(x,y,z).unwrapKey().map(b->b.identifier().getPath()).orElse("");
                        pixels[k]=prior=shade(key,depth,rise);
                        previous=y;
                        lastZ=z;
                    }
                }
            },POOL);
        }
        return CompletableFuture.allOf(jobs).thenApply(unused->Base64.getEncoder().encodeToString(pixels));
    }
    static byte shade(String key,int depth,int rise){
        if(depth>0){
            if(key.contains("frozen"))return MapColor.ICE.getPackedId(NORMAL);
            return MapColor.WATER.getPackedId(depth>24?LOWEST:depth>7?LOW:depth<3?HIGH:NORMAL);
        }
        MapColor color;
        if(key.contains("snow")||key.contains("frozen")||key.equals("grove")||key.equals("jagged_peaks"))color=MapColor.SNOW;
        else if(key.contains("stony")||key.contains("windswept_hills")||key.contains("gravel"))color=MapColor.STONE;
        else if(key.contains("beach")||key.contains("desert"))color=MapColor.SAND;
        else if(key.contains("badlands"))color=MapColor.COLOR_ORANGE;
        else if(key.contains("swamp")||key.contains("taiga")||key.contains("dark_forest"))color=MapColor.COLOR_GREEN;
        else if(key.contains("cherry"))color=MapColor.COLOR_PINK;
        else if(key.contains("mushroom"))color=MapColor.DIRT;
        else if(key.contains("savanna"))color=MapColor.COLOR_YELLOW;
        else if(key.contains("forest")||key.contains("jungle"))color=MapColor.PLANT;
        else color=MapColor.GRASS;
        return color.getPackedId(rise>0?HIGH:rise<0?LOW:NORMAL);
    }
}
