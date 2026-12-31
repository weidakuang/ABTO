package com.abto.gametest;

import java.lang.management.ManagementFactory;
import java.util.*;

/** Real oak/birch/ore placement, frozen bases only; not native generation latency. */
final class NativeFeatureLookupCost {
    private static volatile Object sink;
    static void run(NativeFeaturesPrototype.Base base,int cx,int cz,long seed){
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        bean.setThreadCpuTimeEnabled(true);bean.setThreadAllocatedMemoryEnabled(true);
        long thread=Thread.currentThread().threadId();long[][] cpu=new long[2][9],bytes=new long[2][9];
        for(int round=-12;round<9;round++)for(int turn=0;turn<2;turn++){
            int mode=(round+turn)&1;long start=bean.getCurrentThreadCpuTime(),allocated=bean.getThreadAllocatedBytes(thread);
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)sink=NativeFeaturesPrototype.source(base,seed,cx+dx,cz+dz,mode==1);
            if(round>=0){cpu[mode][round]=(bean.getCurrentThreadCpuTime()-start)/9;bytes[mode][round]=(bean.getThreadAllocatedBytes(thread)-allocated)/9;}
        }
        for(int mode=0;mode<2;mode++){Arrays.sort(cpu[mode]);Arrays.sort(bytes[mode]);}
        System.out.println("ABTO_NATIVE_FEATURE_LOOKUP_COST seed="+seed+" sources_per_sample=9 warmups=12 samples=9 map_cpu_ns="+cpu[0][4]+" indexed_cpu_ns="+cpu[1][4]+" map_bytes="+bytes[0][4]+" indexed_bytes="+bytes[1][4]+" includes_private_copy_and_diff=true excludes_base_generation=true");
    }
}
