package ashfall;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.material.MapColor;
import static net.minecraft.world.level.material.MapColor.Brightness.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.biome.NoiseBiomeResolver;

record WorldChart(int x,int z,int step) {
    static final int RX=15,RZ=4;
    static WorldChart world(ServerLevel w){
        var border=w.getWorldBorder();
        return new WorldChart((int)border.getCenterX(),(int)border.getCenterZ(),
            Math.max(1,(int)Math.ceil(border.getSize()/(RZ*2+1))));
    }
    WorldChart zoom(boolean in,ServerLevel w){
        return new WorldChart(x,z,in?Math.max(1,step/2):Math.min(world(w).step,step*2));
    }
    WorldChart pick(int col,int row){
        if(Math.abs((long)col)>RX||Math.abs((long)row)>RZ)throw new IllegalArgumentException();
        return new WorldChart(x+col*step,z+row*step,step);
    }
    record Estimate(int x,int z,int wave,int ash,boolean approximate){
        WorldChart fit(){return new WorldChart(x,z,Math.max(1,(int)Math.ceil(Math.max(wave,ash*.55)/4)));}
        String legend(){return "§cBlast "+wave+" blocks    §6Ash east → "+ash+" blocks"+(approximate?"  §7(est. Y 64)":"");}
    }
    static Estimate estimate(ServerLevel w,int x,String height,int z,long load){
        var c=Charge.of(load);
        int h=Airburst.offset(height,c);
        boolean guessed=false;
        if(h<0){
            var chunk=w.getChunkSource().getChunkNow(x>>4,z>>4);
            guessed=chunk==null;
            int ground=guessed?64:chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z)+1;
            h=Math.max(0,Integer.parseInt(height)-ground);
        }
        var air=new Airburst(h);
        return new Estimate(x,z,air.wave(c),air.ash(c),guessed);
    }
    // Map colors from loaded columns. Elsewhere sample the world's biome source
    // at sea level without requesting chunks, terrain generation or disk reads.
    static int color(ServerLevel w,NoiseBiomeResolver source,int x,int z){
        var chunk=w.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk!=null){
            int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z);
            if(y<w.getMinY())return 0x323640;
            var at=new BlockPos(x,y,z);
            var block=chunk.getBlockState(at);
            int rgb=block.getMapColor(w,at).col;
            if(rgb!=0)return rgb;
        }
        return biome(source,x,z);
    }
    static int biome(NoiseBiomeResolver source,int x,int z){
        String name=source.getNoiseBiome(x>>2,16,z>>2).unwrapKey().map(k->k.identifier().getPath()).orElse("");
        if(name.contains("ocean"))return name.contains("deep")?0x263e89:0x385fb1;
        if(name.contains("river"))return 0x527cc8;
        if(name.contains("snow")||name.contains("peak")||name.contains("frozen"))return 0xdce8ee;
        if(name.contains("beach")||name.contains("desert"))return 0xe3d390;
        if(name.contains("badlands"))return 0xb97751;
        if(name.contains("forest")||name.contains("taiga")||name.contains("jungle"))return 0x386a39;
        if(name.contains("swamp"))return 0x596b40;
        if(name.contains("savanna"))return 0xb9b35c;
        if(name.contains("mountain")||name.contains("hill")||name.contains("stony"))return 0x90908a;
        return 0x84ad57;
    }
    static final FontDescription FONT=new FontDescription.Resource(
        net.minecraft.resources.Identifier.fromNamespaceAndPath("ashfall","map"));
    int shade(ServerLevel w,NoiseBiomeResolver source,BlockPos pad,Estimate target,int xx,int zz,int granularity,int fallback){
        var point=new BlockPos(xx,64,zz);
        if(!w.getWorldBorder().isWithinBounds(point))return 0x222933;
        int rgb=fallback!=0&&!w.isLoaded(point)?fallback:color(w,source,xx,zz);
        if(target!=null){
            double dx=xx-target.x,dz=zz-target.z,d=Math.hypot(dx,dz);
            if(d-.6*dx<.4*target.ash)rgb=mix(rgb,0xffad34);
            if(d<=target.wave)rgb=mix(rgb,0xff332c);
            if(d<granularity*.5)return target.wave==0?0xffffff:0xff3333;
        }
        if(Math.abs(xx-pad.getX())*2<granularity&&Math.abs(zz-pad.getZ())*2<granularity)return 0x36ffff;
        return rgb;
    }
    Component draw(ServerLevel w,BlockPos pad,Estimate target,String token,boolean pan){
        var source=w.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(w.getChunkSource().randomState());
        var out=Component.empty();
        for(int j=-RZ;j<=RZ;j++){
            if(j!=-RZ)out.append("\n");
            for(int i=-RX;i<=RX;i++){
                int xx=x+step*i,zz=z+step*j;
                boolean inside=w.getWorldBorder().isWithinBounds(new BlockPos(xx,64,zz));
                int base=inside?color(w,source,xx,zz):0x222933;
                int rgb=shade(w,source,pad,target,xx,zz,step,base);
                var style=Style.EMPTY.withColor(rgb).withoutShadow();
                if(token!=null&&inside)style=style.withClickEvent(new ClickEvent.RunCommand("/df panel "+token+(pan?" pan ":" pick ")+i+" "+j))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("X "+xx+"   Z "+zz)));
                var tile=Component.empty().withStyle(s->s.withFont(FONT));
                int sub=Math.round(step/3f);
                for(int n=0;n<9;n++){
                    int px=xx+(n%3-1)*sub,pz=zz+(n/3-1)*sub;
                    int tint=shade(w,source,pad,target,px,pz,Math.max(1,sub),base);
                    String glyph=""+(char)(0xe010+n)+(char)(0xe020+(n==8?3:n%3));
                    tile.append(Component.literal(glyph).withColor(tint));
                }
                out.append(Component.translatableWithFallback("ashfall.map.tile","█",tile).setStyle(style));
            }
            // Vanilla remeasures text at the widest rendered line. Leave room for
            // the last glyph before its one-pixel rewind to avoid a phantom row.
            out.append("\u00a0");
        }
        return out;
    }
    // Sample each map pixel independently, including columns outside loaded chunks.
    java.util.concurrent.CompletableFuture<String> raster(ServerLevel w){
        return raster(w,null);
    }
    java.util.concurrent.CompletableFuture<String> raster(ServerLevel w,java.util.function.BooleanSupplier current){
        var source=w.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(w.getChunkSource().randomState());
        boolean[] remote=new boolean[224*96];
        byte[] pixels=new byte[224*96];
        int[] heights=new int[224];
        for(int j=0;j<96;j++){
            int zz=z+(int)Math.round((j-48)*step/6.0);
            for(int i=0;i<224;i++){
                int xx=x+(int)Math.round((i-112)*step/6.0);
                var at=new BlockPos(xx,64,zz);
                if(!w.getWorldBorder().isWithinBounds(at))continue;
                var chunk=w.getChunkSource().getChunkNow(xx>>4,zz>>4);
                byte pixel;
                if(chunk==null){
                    remote[j*224+i]=true;
                    pixel=0;
                    heights[i]=0;
                }else{
                    int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,xx,zz);
                    var pos=new BlockPos(xx,y,zz);
                    var c=chunk.getBlockState(pos).getMapColor(w,pos);
                    for(int k=0;k<6&&c==MapColor.NONE&&pos.getY()>w.getMinY();k++){
                        pos=pos.below();
                        c=chunk.getBlockState(pos).getMapColor(w,pos);
                    }
                    int delta=heights[i]==0?0:pos.getY()-heights[i];
                    heights[i]=pos.getY();
                    var light=delta>0?HIGH:delta<0?LOW:NORMAL;
                    if(c==MapColor.WATER){
                        int depth=y-chunk.getHeight(Heightmap.Types.OCEAN_FLOOR,xx,zz);
                        light=depth>7?LOW:depth<3?HIGH:NORMAL;
                    }
                    pixel=c.getPackedId(light);
                }
                pixels[j*224+i]=pixel;
            }
        }
        if(current!=null)return SeedTerrain.render(w,this,pixels,remote,current);
        // Chunk and block access stays on the server thread. Only the isolated
        // worldgen resolver and the captured pixel buffers go to the worker.
        return java.util.concurrent.CompletableFuture.supplyAsync(()->{
            var cache=new it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap();
            for(int k=0;k<pixels.length;k++){
                if(!remote[k])continue;
                int xx=x+(int)Math.round((k%224-112)*step/6.0);
                int zz=z+(int)Math.round((k/224-48)*step/6.0);
                long key=((long)(xx>>2)<<32)|((zz>>2)&0xffffffffL);
                if(step<24&&(pixels[k]=cache.get(key))!=0)continue;
                pixels[k]=switch(biome(source,xx,zz)){
                    case 0x263e89 -> MapColor.WATER.getPackedId(LOWEST);
                    case 0x385fb1 -> MapColor.WATER.getPackedId(LOW);
                    case 0x527cc8 -> MapColor.WATER.getPackedId(NORMAL);
                    case 0xdce8ee -> MapColor.SNOW.getPackedId(NORMAL);
                    case 0xe3d390 -> MapColor.SAND.getPackedId(NORMAL);
                    case 0xb97751 -> MapColor.COLOR_ORANGE.getPackedId(LOW);
                    case 0x386a39 -> MapColor.PLANT.getPackedId(LOW);
                    case 0x596b40 -> MapColor.COLOR_GREEN.getPackedId(LOW);
                    case 0xb9b35c -> MapColor.GRASS.getPackedId(LOW);
                    case 0x90908a -> MapColor.STONE.getPackedId(NORMAL);
                    default -> MapColor.GRASS.getPackedId(NORMAL);
                };
                if(step<24)cache.put(key,pixels[k]);
            }
            return java.util.Base64.getEncoder().encodeToString(pixels);
        });
    }
    static int mix(int base,int color){return ((base&0xfcfcfc)>>2)+3*((color&0xfcfcfc)>>2);}
}
