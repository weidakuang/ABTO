package com.abto.gametest;

import com.abto.core.Snapshot;
import com.abto.minecraft.ChunkSnapshots;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import net.minecraft.core.RegistryAccess;

/** Alternating thread-CPU/allocation microbenchmark, not an end-to-end speed gate. */
final class NativeInstallableBenchmark {
    private static volatile Object sink;
    static void run(Snapshot snapshot,ChunkSnapshots.Installable generated,RegistryAccess registry,int x,int z,int min,int count)throws Exception {
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        bean.setThreadCpuTimeEnabled(true);bean.setThreadAllocatedMemoryEnabled(true);
        long id=Thread.currentThread().threadId();
        for(int i=0;i<60;i++)sink=ChunkSnapshots.packet(snapshot,registry,x,z,min,count,(i&1)==0?generated:null);
        long[][] cpu=new long[2][9],bytes=new long[2][9];
        for(int round=0;round<9;round++)for(int turn=0;turn<2;turn++) {
            int mode=(round+turn)&1;long c=bean.getCurrentThreadCpuTime(),b=bean.getThreadAllocatedBytes(id);
            for(int i=0;i<20;i++)sink=ChunkSnapshots.packet(snapshot,registry,x,z,min,count,mode==1?generated:null);
            cpu[mode][round]=(bean.getCurrentThreadCpuTime()-c)/20;bytes[mode][round]=(bean.getThreadAllocatedBytes(id)-b)/20;
        }
        for(int m=0;m<2;m++){Arrays.sort(cpu[m]);Arrays.sort(bytes[m]);}
        System.out.println("ABTO_INSTALLABLE_COST sections="+count+" old_cpu_ns="+cpu[0][4]+" new_cpu_ns="+cpu[1][4]+" old_bytes="+bytes[0][4]+" new_bytes="+bytes[1][4]);
        sink=null;
    }
}
