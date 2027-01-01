package com.abto.client;

import com.sun.jna.platform.mac.CoreFoundation.*;
import com.sun.jna.platform.mac.IOKit.*;
import com.sun.jna.platform.mac.IOKitUtil;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import oshi.software.os.OSProcess;

final class ProcessMetrics {
    private static final AtomicBoolean busy=new AtomicBoolean();
    private static volatile long rss=-1;
    private static volatile double gpu=-1;
    private static OSProcess process;
    private static boolean memoryAvailable=true;
    private static boolean apple=System.getProperty("os.name","").startsWith("Mac");
    private static long lastGpu, lastWall;

    private ProcessMetrics(){}

    static void refresh(){
        if(!busy.compareAndSet(false,true))return;
        CompletableFuture.runAsync(()->{
            try{
                if(memoryAvailable){
                    try{
                        if(process==null)process=new oshi.SystemInfo().getOperatingSystem().getCurrentProcess();
                        rss=process!=null&&process.updateAttributes()?process.getResidentSetSize():-1;
                    }catch(RuntimeException|LinkageError unsupported){memoryAvailable=false;rss=-1;}
                }
                if(apple){
                    try{
                        long used=Apple.gpuTime(),now=System.nanoTime();
                        gpu=lastWall!=0&&now-lastWall<3_000_000_000L&&used>lastGpu&&lastGpu>0?
                            100.0*(used-lastGpu)/(now-lastWall):-1;
                        lastWall=now;
                        lastGpu=used;
                    }catch(RuntimeException|LinkageError unsupported){apple=false;gpu=-1;}
                }
            }finally{busy.set(false);}
        });
    }
    static long residentBytes(){return rss;}
    static double gpuLoad(){return gpu;}

    private static final class Apple {
        private static final String PID="pid "+ProcessHandle.current().pid()+",";
        private static final CFStringRef APP=CFStringRef.createCFString("AppUsage");
        private static final CFStringRef TIME=CFStringRef.createCFString("accumulatedGPUTime");

        static long gpuTime(){
            var accelerators=IOKitUtil.getMatchingServices("IOAccelerator");
            if(accelerators==null)return 0;
            long total=0;
            try{
                IORegistryEntry device;
                while((device=accelerators.next())!=null){
                    try{total+=readClients(device);}finally{device.release();}
                }
            }finally{accelerators.release();}
            return total;
        }

        private static long readClients(IORegistryEntry device){
            var clients=device.getChildIterator("IOService");
            if(clients==null)return 0;
            long total=0;
            try{
                IORegistryEntry entry;
                while((entry=clients.next())!=null){
                    try{
                        if(!entry.conformsTo("AGXDeviceUserClient"))continue;
                        String creator=entry.getStringProperty("IOUserClientCreator");
                        if(creator==null||!creator.startsWith(PID))continue;
                        var property=entry.createCFProperty(APP);
                        if(property==null)continue;
                        try{
                            var samples=new CFArrayRef(property.getPointer());
                            int count=samples.getCount();
                            for(int i=0;i<count;i++){
                                var sample=new CFDictionaryRef(samples.getValueAtIndex(i));
                                var ns=sample.getValue(TIME);
                                if(ns!=null)total+=new CFNumberRef(ns).longValue();
                            }
                        }finally{property.release();}
                    }finally{entry.release();}
                }
            }finally{clients.release();}
            return total;
        }
    }
}
