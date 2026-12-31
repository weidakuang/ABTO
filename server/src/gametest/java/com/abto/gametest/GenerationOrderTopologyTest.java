package com.abto.gametest;

import com.abto.core.GenerationOrder;
import com.abto.minecraft.WorldgenPriorities;
import java.util.*;
import net.minecraft.world.level.chunk.status.*;

/** Full native pyramid plus independent breadth-first decoration dependencies. */
final class GenerationOrderTopologyTest {
    private record Point(int x,int z,int stage){}
    static void run(){try{
        var plan=WorldgenPriorities.class.getDeclaredMethod("plan",int.class,int.class,GenerationOrder.class);plan.setAccessible(true);
        var ty=Class.forName("com.abto.minecraft.WorldgenPriorities$Plan");var ps=ty.getDeclaredMethod("positions");var ss=ty.getDeclaredMethod("stages");ps.setAccessible(true);ss.setAccessible(true);
        long checked=0;
        // Interleave versions to detect a topology cache that omits rule identity.
        for(int repeat=0;repeat<2;repeat++)for(int phase=0;phase<16;phase++)for(var order:GenerationOrder.values()){
            int period=order==GenerationOrder.TILED_V3?4:3;if(phase>=period*period)continue;
            int x=phase/period,z=phase%period;int version=order==GenerationOrder.TILED_V3?3:order==GenerationOrder.COMPACT_V2?2:1;
            var expected=new HashSet<Point>();var queue=new ArrayDeque<Point>();queue.add(new Point(x,z,ChunkStatus.INITIALIZE_LIGHT.getIndex()));
            while(!queue.isEmpty()){
                var p=queue.removeFirst();if(p.stage==0||!expected.add(p))continue;
                var status=ChunkStatus.getStatusList().get(p.stage);var dependencies=ChunkPyramid.GENERATION_PYRAMID.getStepTo(status).directDependencies();
                for(int distance=0;distance<dependencies.size();distance++)for(int dx=-distance;dx<=distance;dx++)for(int dz=-distance;dz<=distance;dz++)
                    if(Math.max(Math.abs(dx),Math.abs(dz))==distance)queue.addLast(new Point(p.x+dx,p.z+dz,dependencies.get(distance).getIndex()));
                if(status==ChunkStatus.FEATURES||status==ChunkStatus.INITIALIZE_LIGHT){
                    boolean features=status==ChunkStatus.FEATURES;int radius=features?2:1;
                    for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
                        if(dx==0&&dz==0)continue;int nx=p.x+dx,nz=p.z+dz;
                        if(!features||OrderTestRules.rank(nx,nz,version)<OrderTestRules.rank(p.x,p.z,version))queue.addLast(new Point(nx,nz,ChunkStatus.FEATURES.getIndex()));
                    }
                }
            }
            var result=plan.invoke(null,ChunkStatus.INITIALIZE_LIGHT.getIndex(),phase,order);long[] positions=(long[])ps.invoke(result);int[] stages=(int[])ss.invoke(result);
            var actual=new HashSet<Point>();for(int i=0;i<positions.length;i++)actual.add(new Point(x+(int)positions[i],z+(int)(positions[i]>>32),stages[i]));
            if(!actual.equals(expected))throw new AssertionError("rule topology differs "+order+" phase="+phase);
            checked+=actual.size();
            if(repeat==0){
                var counts=new LinkedHashMap<String,Integer>();for(var status:List.of(ChunkStatus.STRUCTURE_STARTS,ChunkStatus.BIOMES,ChunkStatus.NOISE,ChunkStatus.FEATURES))
                    counts.put(status.toString(),(int)actual.stream().filter(p->p.stage==status.getIndex()).count());
                System.out.println("ABTO_ORDER_TOPOLOGY_COUNTS order="+order+" phase="+phase+" counts="+counts);
            }
        }
        System.out.println("ABTO_ORDER_TOPOLOGY_PASS versions=3 phases=34 interleaved_cache=true checked="+checked);
    }catch(ReflectiveOperationException e){throw new RuntimeException("versioned order topology",e);}}
}
