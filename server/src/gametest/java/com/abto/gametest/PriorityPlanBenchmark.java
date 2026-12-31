package com.abto.gametest;

import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Same inputs, interleaved old/new thread CPU and allocated bytes; no timing pass threshold. */
final class PriorityPlanBenchmark {
    private record Target(Method method,Map<Object,Integer> roots){}
    private static volatile Object sink;
    static void run(ServerLevel level){
        try {
            var targets=new Target[2];
            for(int i=0;i<2;i++){
                var name=i==0?"com.abto.gametest.LegacyWorldgenPriorities":"com.abto.minecraft.WorldgenPriorities";
                var node=Class.forName(name+"$Node");var ctor=node.getDeclaredConstructors()[0];ctor.setAccessible(true);
                var roots=new HashMap<Object,Integer>();
                for(int x=-8;x<8;x++)for(int z=-8;z<8;z++){
                    int distance=Math.max(Math.abs(x),Math.abs(z));
                    roots.put(ctor.newInstance(level,65536+x,65536+z,ChunkStatus.FULL.getIndex()),distance<=3?-128+distance:-64+distance);
                }
                var method=Class.forName(name).getDeclaredMethod("expand",Map.class);method.setAccessible(true);
                targets[i]=new Target(method,roots);
            }
            var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
            bean.setThreadCpuTimeEnabled(true);bean.setThreadAllocatedMemoryEnabled(true);
            long id=Thread.currentThread().threadId();long[][] cpu=new long[2][7],bytes=new long[2][7];int[] count=new int[2];
            for(int round=-4;round<7;round++)for(int step=0;step<2;step++){
                int i=(round+step)&1;var target=targets[i];long c=bean.getCurrentThreadCpuTime(),b=bean.getThreadAllocatedBytes(id);
                var result=(Map<?,?>)target.method.invoke(null,target.roots);sink=result;
                long elapsed=bean.getCurrentThreadCpuTime()-c,allocated=bean.getThreadAllocatedBytes(id)-b;
                if(round>=0){cpu[i][round]=elapsed;bytes[i][round]=allocated;count[i]=result.size();}
            }
            for(int i=0;i<2;i++){Arrays.sort(cpu[i]);Arrays.sort(bytes[i]);}
            if(count[0]!=count[1])throw new AssertionError("planner comparison changed key count");
            System.out.println("ABTO_PRIORITY_PLAN_COST roots=256 keys="+count[0]+" old_cpu_ns="+cpu[0][3]+" new_cpu_ns="+cpu[1][3]+" old_bytes="+bytes[0][3]+" new_bytes="+bytes[1][3]);
            sink=null;
        }catch(ReflectiveOperationException error){throw new RuntimeException(error);}
    }
}
