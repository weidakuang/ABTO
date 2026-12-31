package com.abto.gametest;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;

/** Per-field bounds/order tests plus independently calculated light fixtures. */
final class NativeFeatureLightingTest {
    static void run(NativeFeaturesPrototype.Base base,int cx,int cz,long seed){
        long started=System.nanoTime();var sources=new ArrayList<NativeFeaturesPrototype.Result>();var localSources=new ArrayList<NativeFeaturesPrototype.Result>();
        for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++){
            var source=NativeFeaturesPrototype.source(base,seed,cx+dx,cz+dz);sources.add(source);
            if(Math.abs(dx)<=3&&Math.abs(dz)<=3)localSources.add(source);
        }
        var global=new LinkedHashMap<Long,ProtoChunk>();var local=new LinkedHashMap<Long,ProtoChunk>();
        long heights=0;
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
            var pos=new ChunkPos(cx+dx,cz+dz);var target=NativeFeaturesPrototype.assemble(base,pos,sources);
            var chunk=NativeFeaturesPrototype.materialize(base,pos,target);heights+=heights(chunk);global.put(pos.pack(),chunk);
            if(Math.abs(dx)<=1&&Math.abs(dz)<=1){
                var inner=NativeFeaturesPrototype.materialize(base,pos,NativeFeaturesPrototype.assemble(base,pos,localSources));
                heights+=heights(inner);local.put(pos.pack(),inner);
            }
        }
        var big=NativeFeatureLighting.light(global,order(global),true,false);
        var small=NativeFeatureLighting.light(local,order(local).reversed(),true,true);
        var center=new ChunkPos(cx,cz);long values=compare(base,center,big,small);
        // Rebuild another private engine on the same immutable block fields.
        var shuffled=order(local);Collections.shuffle(shuffled,new Random(0x4219));
        var again=NativeFeatureLighting.light(local,shuffled,true,false);values+=compare(base,center,big,again);
        NativeFeaturePacketTest.run(base,global.get(center.pack()),big,local.get(center.pack()),again);
        long known=synthetic(base,cx,cz);
        System.out.println("ABTO_NATIVE_FEATURE_LIGHTING_PASS height_fields="+heights+" light_values="+values+" analytical_values="+known+" global_chunks=25 local_chunks=9 sky_and_block=true different_orders=true no_authority_access=true elapsed_ms="+(System.nanoTime()-started)/1e6);
    }
    private static List<ChunkPos> order(Map<Long,ProtoChunk> chunks){return new ArrayList<>(chunks.values().stream().map(ProtoChunk::getPos).toList());}
    private static long heights(ProtoChunk chunk){
        long count=0;var p=new BlockPos.MutableBlockPos();
        for(var type:Heightmap.Types.values())for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            int expected=chunk.getMinY()-1;
            for(int y=chunk.getMaxY();y>=chunk.getMinY();y--)if(type.isOpaque().test(chunk.getBlockState(p.set(chunk.getPos().getMinBlockX()+x,y,chunk.getPos().getMinBlockZ()+z)))){expected=y;break;}
            if(chunk.getHeight(type,x,z)!=expected)throw new AssertionError("heightmap differs from direct column scan "+type+" "+p);count++;
        }
        return count;
    }
    private static long compare(NativeFeaturesPrototype.Base base,ChunkPos pos,LevelLightEngine a,LevelLightEngine b){
        long count=0;var p=new BlockPos.MutableBlockPos();
        // Include the light-section padding carried by native initial packets.
        for(var layer:LightLayer.values())for(int y=base.minY()-16;y<base.minY()+base.height()+16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            p.set(pos.getMinBlockX()+x,y,pos.getMinBlockZ()+z);
            int expected=a.getLayerListener(layer).getLightValue(p),actual=b.getLayerListener(layer).getLightValue(p);
            if(expected!=actual)throw new AssertionError("lighting extent/order mismatch "+layer+" "+p+" expected="+expected+" actual="+actual);count++;
        }
        return count;
    }
    private static long synthetic(NativeFeaturesPrototype.Base base,int cx,int cz){
        var empty=new HashMap<Long,LevelChunkSection[]>();var factory=PalettedContainerFactory.create(base.registries());
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
            var sections=new LevelChunkSection[base.height()/16];for(int s=0;s<sections.length;s++)sections[s]=new LevelChunkSection(factory);
            empty.put(ChunkPos.pack(cx+dx,cz+dz),sections);
        }
        var fixture=new NativeFeaturesPrototype.Base(Map.copyOf(empty),base.minY(),base.height(),base.registries(),base.skylight());
        int roof=base.minY()+128,sourceY=roof-16;var center=new ChunkPos(cx,cz);var emitter=new BlockPos(center.getMaxBlockX()+1,sourceY,center.getMinBlockZ()+8);
        var region=new LinkedHashMap<Long,ProtoChunk>();
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
            var pos=new ChunkPos(cx+dx,cz+dz);var writes=new HashMap<BlockPos,NativeFeaturesPrototype.Write>();
            // Opaque roof over three chunks each way: no horizontal skylight
            // can travel sixteen blocks into the center below the roof.
            if(Math.abs(dx)<=1&&Math.abs(dz)<=1)for(int z=0;z<16;z++)for(int x=0;x<16;x++)writes.put(new BlockPos(pos.getMinBlockX()+x,roof,pos.getMinBlockZ()+z),new NativeFeaturesPrototype.Write(pos.x(),pos.z(),Blocks.STONE.defaultBlockState()));
            if(emitter.getX()>>4==pos.x()&&emitter.getZ()>>4==pos.z())writes.put(emitter,new NativeFeaturesPrototype.Write(pos.x(),pos.z(),Blocks.GLOWSTONE.defaultBlockState()));
            region.put(pos.pack(),NativeFeaturesPrototype.materialize(fixture,pos,new NativeFeaturesPrototype.Target(Map.copyOf(writes),List.of())));
        }
        var lit=NativeFeatureLighting.light(region,order(region).reversed(),true,true);long count=0;var p=new BlockPos.MutableBlockPos();
        for(int y=fixture.minY();y<fixture.minY()+fixture.height();y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            p.set(center.getMinBlockX()+x,y,center.getMinBlockZ()+z);
            int block=y>=roof?0:Math.max(0,15-Math.abs(p.getX()-emitter.getX())-Math.abs(y-emitter.getY())-Math.abs(p.getZ()-emitter.getZ()));
            int sky=y>roof?15:0;
            if(lit.getLayerListener(LightLayer.BLOCK).getLightValue(p)!=block||lit.getLayerListener(LightLayer.SKY).getLightValue(p)!=sky)throw new AssertionError("analytical roof/seam light mismatch "+p);
            count+=2;
        }
        var dark=NativeFeatureLighting.light(region,order(region),false,false);
        if(dark.getLayerListener(LightLayer.SKY).getLightValue(new BlockPos(center.getMinBlockX(),roof+1,center.getMinBlockZ()))!=0)throw new AssertionError("skylight-disabled dimension gained sky light");
        return count+1;
    }
}
