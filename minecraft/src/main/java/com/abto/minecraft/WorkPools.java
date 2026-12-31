package com.abto.minecraft;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class WorkPools implements AutoCloseable {
    public final ThreadPoolExecutor codec,io;
    public WorkPools(String side) {codec=pool(side+"-codec",AbtoConfig.options().codecThreads(),128);io=pool(side+"-io",AbtoConfig.options().ioThreads(),64);}
    public static ThreadPoolExecutor pool(String name,int threads,int queue) {
        int bounded=Math.clamp(threads,1,16);var index=new AtomicInteger();
        return new ThreadPoolExecutor(bounded,bounded,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(queue),r->{
            var thread=new Thread(r,"ABTO-"+name+"-"+index.incrementAndGet());thread.setDaemon(true);thread.setPriority(Thread.NORM_PRIORITY-1);return thread;
        },new ThreadPoolExecutor.AbortPolicy());
    }
    @Override public void close(){codec.shutdownNow();io.shutdownNow();}
}
