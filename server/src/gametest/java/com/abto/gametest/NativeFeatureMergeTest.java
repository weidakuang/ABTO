package com.abto.gametest;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.ticks.*;

/** Separate oracle and adversarial seam cases for the test-only rules. */
final class NativeFeatureMergeTest {
    private static String key(NativeFeaturesPrototype.TickIntent t){
        String type=t.type() instanceof net.minecraft.world.level.block.Block b?"block/"+BuiltInRegistries.BLOCK.getKey(b):"fluid/"+BuiltInRegistries.FLUID.getKey((net.minecraft.world.level.material.Fluid)t.type());
        return t.pos().getX()+","+t.pos().getY()+","+t.pos().getZ()+"/"+type;
    }
    static void compareTicks(NativeFeaturesPrototype.Base base,ChunkPos pos,Map<BlockPos,NativeFeaturesPrototype.Write> states,
                             List<NativeFeaturesPrototype.TickIntent> proposals,NativeFeaturesPrototype.Target actual){
        // Sort first, then retain first applicable key. Implementation reduces
        // by key first and sorts later; no production merge helper is shared.
        var candidates=new ArrayList<>(proposals);
        candidates.sort(Comparator.comparingInt(NativeFeaturesPrototype.TickIntent::delay).thenComparingInt(t->t.priority().getValue()));
        var expected=new HashMap<String,NativeFeaturesPrototype.TickIntent>();
        for(var t:candidates){
            if(t.pos().getX()>>4!=pos.x()||t.pos().getZ()>>4!=pos.z())continue;
            var write=states.get(t.pos());var state=write==null?base.get(t.pos()):write.state();
            if(t.type()!=state.getBlock()&&t.type()!=state.getFluidState().getType())continue;
            expected.putIfAbsent(key(t),t);
        }
        var found=new HashMap<String,NativeFeaturesPrototype.TickIntent>();
        for(var t:actual.ticks())if(found.put(key(t),t)!=null)throw new AssertionError("duplicate target tick");
        if(!expected.equals(found))throw new AssertionError("merged tick oracle differs");
        var chunk=NativeFeaturesPrototype.materialize(base,pos,actual);
        var packed=new HashMap<String,NativeFeaturesPrototype.TickIntent>();
        for(var tick:((ProtoChunkTicks<?>)chunk.getBlockTicks()).scheduledTicks())add(packed,tick);
        for(var tick:((ProtoChunkTicks<?>)chunk.getFluidTicks()).scheduledTicks())add(packed,tick);
        if(!expected.equals(packed))throw new AssertionError("private native tick containers lost delay/type/priority/position");
    }
    private static void add(Map<String,NativeFeaturesPrototype.TickIntent> out,SavedTick<?> tick){
        var t=new NativeFeaturesPrototype.TickIntent(tick.pos(),tick.type(),tick.delay(),tick.priority());
        if(out.put(key(t),t)!=null)throw new AssertionError("duplicate materialized tick");
    }
    static void run(NativeFeaturesPrototype.Base base,int cx,int cz){
        var target=new ChunkPos(cx,cz);int x=target.getMaxBlockX(),z=target.getMinBlockZ()+8,y=base.minY()+base.height()-16;
        var trunk=new BlockPos(x+6,y,z);var wet=new BlockPos(x,y,z+3);var orphan=new BlockPos(x,y,z+7);
        var writes=new HashMap<BlockPos,NativeFeaturesPrototype.Write>();
        // A source two chunks away may reach the adjacent chunk. Its trunk at
        // target+6 determines the distance-six leaf just inside this target.
        writes.put(trunk,new NativeFeaturesPrototype.Write(cx+2,cz,Blocks.OAK_LOG.defaultBlockState()));
        for(int dx=0;dx<6;dx++)writes.put(new BlockPos(x+dx,y,z),new NativeFeaturesPrototype.Write(cx+1,cz,Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE,1)));
        writes.put(wet,new NativeFeaturesPrototype.Write(cx,cz,Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.WATERLOGGED,true)));
        writes.put(orphan,new NativeFeaturesPrototype.Write(cx,cz,Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE,1)));
        var leaf=new BlockPos(x,y,z);
        var intents=List.of(new NativeFeaturesPrototype.TickIntent(leaf,Blocks.OAK_LEAVES,3,TickPriority.NORMAL),
            new NativeFeaturesPrototype.TickIntent(leaf,Blocks.OAK_LEAVES,1,TickPriority.LOW),
            new NativeFeaturesPrototype.TickIntent(leaf,Blocks.OAK_LEAVES,1,TickPriority.HIGH),
            new NativeFeaturesPrototype.TickIntent(leaf,Blocks.BIRCH_LEAVES,0,TickPriority.EXTREMELY_HIGH),
            new NativeFeaturesPrototype.TickIntent(trunk,Blocks.OAK_LOG,0,TickPriority.NORMAL),
            new NativeFeaturesPrototype.TickIntent(wet,Fluids.WATER,5,TickPriority.NORMAL));
        var source=new NativeFeaturesPrototype.Result(Map.copyOf(writes),intents,0,0,0,0);
        var actual=NativeFeaturesPrototype.assemble(base,target,List.of(source,source));
        if(actual.writes().get(leaf).state().getValue(LeavesBlock.DISTANCE)!=6)throw new AssertionError("distance-six seam lost remote source");
        if(actual.writes().get(orphan).state().getValue(LeavesBlock.DISTANCE)!=7)throw new AssertionError("disconnected leaf retained stale distance");
        if(!actual.writes().get(wet).state().getValue(LeavesBlock.WATERLOGGED))throw new AssertionError("repair lost unrelated property");
        if(actual.ticks().size()!=2||actual.ticks().getFirst().priority()!=TickPriority.HIGH)throw new AssertionError("tick arbitration failed");
        compareTicks(base,target,actual.writes(),intents,actual);
        try{
            NativeFeaturesPrototype.materialize(base,target,new NativeFeaturesPrototype.Target(Map.of(trunk,writes.get(trunk)),List.of()));
            throw new AssertionError("out-of-chunk write silently wrapped");
        }catch(IllegalArgumentException required){}
        try{
            NativeFeaturesPrototype.materialize(base,target,new NativeFeaturesPrototype.Target(Map.of(),List.of(intents.get(4))));
            throw new AssertionError("out-of-chunk tick accepted");
        }catch(IllegalArgumentException required){}
        System.out.println("ABTO_NATIVE_FEATURE_MERGE_PASS distance_six_seam=true orphan_leaf=true fluid_tick=true duplicate_and_stale_ticks=true private_native_queues=true");
    }
}
