package com.abto.gametest;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.density.*;
import com.abto.minecraft.mixin.GradientDensityAccess;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.*;

/** Original seed-bound samplers supply expected doubles and quantized climate points. */
final class ClimateCompilerTest {
    private static volatile long sink;
    private static DensityFunction[] channels(Climate.Sampler s){return new DensityFunction[]{s.temperature(),s.humidity(),s.continentalness(),s.erosion(),s.depth(),s.weirdness()};}
    static void run(ServerLevel level){
        long comparisons=0,quantized=0;int changed=0;
        var seeded=new ArrayList<Climate.Sampler>();var compiled=new ArrayList<Climate.Sampler>();
        for(var settings:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END))for(long seed:new long[]{0,42,-1,Long.MIN_VALUE,Long.MAX_VALUE}){
            var original=RandomState.create(level.registryAccess(),settings,seed).sampler();
            var code=ClimateCompiler.compile(original);if(original!=code)changed++;
            if(code.spawnTarget()!=original.spawnTarget())throw new AssertionError("spawn targets replaced");
            var a=channels(original);var b=channels(code);
            for(int i=0;i<1024;i++){
                int x=(i%32-16)*4093,y=(i%113)-32,z=(i/32-16)*4099;
                if(i==0)x=Integer.MAX_VALUE;if(i==1)z=Integer.MIN_VALUE;
                var p=new DensityFunction.SinglePointContext(QuartPos.toBlock(x),QuartPos.toBlock(y),QuartPos.toBlock(z));
                for(int j=0;j<6;j++){if(Double.doubleToLongBits(a[j].compute(p))!=Double.doubleToLongBits(b[j].compute(p)))throw new AssertionError("climate double mismatch "+settings+" seed="+seed+" channel="+j);comparisons++;}
                if(!original.sample(x,y,z).equals(code.sample(x,y,z)))throw new AssertionError("quantized climate mismatch");quantized++;
            }
            seeded.add(original);compiled.add(code);
            if(settings.equals(NoiseGeneratorSettings.OVERWORLD)&&seed==42)cost(original,code);
        }
        if(changed<5)throw new AssertionError("climate expressions not compiled");
        // The same template in multiple seeds must retain each world's own immutable noise bindings.
        try(var workers=Executors.newFixedThreadPool(4)){
            var jobs=new ArrayList<Future<?>>();for(int i=0;i<seeded.size();i++){
                var a=seeded.get(i);var b=compiled.get(i);jobs.add(workers.submit(()->{for(int n=0;n<256;n++)if(!a.sample(n*41,n%96-16,-n*31).equals(b.sample(n*41,n%96-16,-n*31)))throw new AssertionError("parallel seed leaked");}));
            }
            for(var job:jobs)job.get(15,TimeUnit.SECONDS);
        }catch(Exception e){throw new AssertionError(e);}
        ClimateShiftReuseTest.run();lazy();nativeWorker(level);
        System.out.println("ABTO_CLIMATE_PARITY_PASS doubles="+comparisons+" quantized="+quantized+" seeds=5 dimensions=3 parallel_bindings=true spawn_targets_preserved=true");
    }
    private static void cost(Climate.Sampler original,Climate.Sampler compiled){
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();long thread=Thread.currentThread().threadId();
        if(!bean.isCurrentThreadCpuTimeSupported()||!bean.isThreadAllocatedMemorySupported())throw new AssertionError("climate CPU measurement unavailable");
        if(!bean.isThreadCpuTimeEnabled())bean.setThreadCpuTimeEnabled(true);if(!bean.isThreadAllocatedMemoryEnabled())bean.setThreadAllocatedMemoryEnabled(true);
        var samplers=new Climate.Sampler[]{original,compiled};long[][] cpu=new long[2][9],bytes=new long[2][9];
        for(int round=-48;round<9;round++)for(int turn=0;turn<2;turn++){
            int variant=(round+turn)&1;long t=bean.getCurrentThreadCpuTime(),b=bean.getThreadAllocatedBytes(thread),sum=0;
            for(int n=0;n<512;n++)sum+=samplers[variant].sample((n%32-16)*257,n%96-16,(n/32-8)*263).hashCode();sink=sum;
            if(round>=0){cpu[variant][round]=bean.getCurrentThreadCpuTime()-t;bytes[variant][round]=bean.getThreadAllocatedBytes(thread)-b;}
        }
        for(int n=0;n<2;n++){Arrays.sort(cpu[n]);Arrays.sort(bytes[n]);}
        System.out.println("ABTO_CLIMATE_COST points=512 warmups=48 samples=9 native_cpu_ns="+cpu[0][4]+" compiled_cpu_ns="+cpu[1][4]+" native_bytes="+bytes[0][4]+" compiled_bytes="+bytes[1][4]);
    }
    private static Climate.Sampler sampler(DensityFunction f){return new Climate.Sampler(f,f,f,f,f,f,List.of());}
    private static final class Gated implements DensityFunction.SimpleFunction,GradientDensityAccess {
        final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);final AtomicBoolean fail=new AtomicBoolean();
        public int abto$fromY(){entered.countDown();try{if(!release.await(5,TimeUnit.SECONDS))throw new AssertionError("climate compile held too long");}catch(InterruptedException e){throw new AssertionError(e);}if(fail.getAndSet(false))throw new IllegalStateException("injected compile failure");return -64;}
        public int abto$toY(){return 320;}public double abto$fromValue(){return -1;}public double abto$toValue(){return 1;}
        public double compute(DensityFunction.FunctionContext c){return Mth.clampedMap(c.blockY(),-64,320,-1,1);}
        public double minValue(){return -1;}public double maxValue(){return 1;}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private static void lazy(){
        var gate=new Gated();var original=sampler(gate.square().abs());var lazy=new ClimateCompiler.Lazy();
        if(lazy.get(original,false)!=original||gate.entered.getCount()!=1)throw new AssertionError("ineligible caller compiled");
        long before=ClimateCompiler.publishedStates();
        try(var pool=Executors.newFixedThreadPool(4)){
            var first=pool.submit(()->lazy.get(original,true));
            try{
                if(!gate.entered.await(3,TimeUnit.SECONDS))throw new AssertionError("compile not entered");
                var other=pool.submit(()->lazy.get(original,true));
                if(other.get(1,TimeUnit.SECONDS)!=original)throw new AssertionError("in-progress sampler leaked");
            }finally{gate.release.countDown();}
            var ready=first.get(5,TimeUnit.SECONDS);
            if(ready==original||lazy.get(original,true)!=ready||lazy.get(original,false)!=original||ClimateCompiler.publishedStates()!=before+1)throw new AssertionError("lazy publication/guard failed");
            var jobs=new ArrayList<Future<?>>();for(int i=0;i<32;i++)jobs.add(pool.submit(()->{if(lazy.get(original,true)!=ready)throw new AssertionError("ready sampler was rebuilt");}));for(var job:jobs)job.get();
        }catch(Exception e){throw new AssertionError(e);}
        var broken=new Gated();broken.release.countDown();broken.fail.set(true);var src=sampler(broken.square().abs());var retry=new ClimateCompiler.Lazy();
        try{retry.get(src,true);throw new AssertionError("compilation error swallowed");}catch(IllegalStateException expected){}
        if(retry.get(src,true)==src)throw new AssertionError("failed compile permanently blocked publication");
        System.out.println("ABTO_CLIMATE_LAZY_PASS nonblocking=true atomic_publication=true once=true guarded=true failure_retry=true");
    }
    private static void nativeWorker(ServerLevel level){
        boolean enabled=com.abto.minecraft.AbtoConfig.options().densityCompiler();
        var state=RandomState.create(level.registryAccess(),NoiseGeneratorSettings.OVERWORLD,987123L);var original=state.sampler();long before=ClimateCompiler.publishedStates();
        try(var executor=new RegionExecutor(4,"climate-parity")){
            var jobs=new ArrayList<CompletableFuture<Climate.Sampler>>();
            for(int i=0;i<16;i++)jobs.add(executor.submit(0,Set.of(),Set.of(),()->CompletableFuture.completedFuture(state.sampler())));
            CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new)).get(10,TimeUnit.SECONDS);
            var result=executor.submit(0,Set.of(),Set.of(),()->CompletableFuture.completedFuture(state.sampler())).get(5,TimeUnit.SECONDS);
            if((enabled?result==original:result!=original)||ClimateCompiler.publishedStates()!=before+(enabled?1:0)||state.sampler()!=original)throw new AssertionError("native RandomState hook/worker guard failed");
            for(int n=0;n<256;n++)if(!original.sample(n*7,n%96-16,n*11).equals(result.sample(n*7,n%96-16,n*11)))throw new AssertionError("native worker climate mismatch");
        }catch(Exception e){throw new AssertionError(e);}
        System.out.println("ABTO_CLIMATE_NATIVE_WORKER_PASS enabled="+enabled+" once=true owner_original=true parallel_callers=true");
    }
}
