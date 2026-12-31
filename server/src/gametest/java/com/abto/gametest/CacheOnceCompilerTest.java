package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import com.abto.minecraft.mixin.CacheOnceAccess;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;

/** Independent unchanged native cache methods, separate owner/counter/array instances. */
final class CacheOnceCompilerTest {
    private static final double[] EDGES={0.,-0.,1.,-1.,Double.MIN_VALUE,Double.MAX_VALUE,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NaN,Double.longBitsToDouble(0x7ffddb972d486a4fL)};
    private static final DensityFunctions.BeardifierOrMarker EMPTY=new DensityFunctions.BeardifierOrMarker(){
        public double compute(DensityFunction.FunctionContext c){return 0;}public double minValue(){return 0;}public double maxValue(){return 0;}
    };
    private static final class Leaf implements DensityFunction.SimpleFunction {
        final List<String> trace=new ArrayList<>();final int salt;DensityFunction cache;NoiseChunk owner;boolean reentrant;
        Leaf(int salt){this.salt=salt;}
        public double compute(DensityFunction.FunctionContext c){
            int x=c.blockX();trace.add("leaf:"+x+":"+c.blockY()+":"+c.blockZ());
            if(x==17)throw new IllegalArgumentException("once delegate failure");
            if(reentrant&&x==5)return cache.compute(owner)+1;
            return EDGES[Math.floorMod(x+salt,EDGES.length)];
        }
        public double minValue(){return Double.NEGATIVE_INFINITY;}public double maxValue(){return Double.POSITIVE_INFINITY;}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private record Fixture(NoiseChunk owner,Leaf leaf,DensityFunction cache,DensityFunction output){}
    private static Fixture fixture(ServerLevel level,net.minecraft.resources.ResourceKey<NoiseGeneratorSettings> key,int salt,boolean compile,boolean compiledOperand)throws Exception{
        var settings=level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();
        var owner=new NoiseChunk(1,RandomState.create(level.registryAccess(),key,salt),0,0,settings.noiseSettings(),EMPTY,settings,(x,y,z)->new Aquifer.FluidStatus(63,Blocks.WATER.defaultBlockState()),Blender.empty());
        var leaf=new Leaf(salt);leaf.owner=owner;
        var input=leaf.abs().square().halfNegative();
        var type=Class.forName("net.minecraft.world.level.levelgen.NoiseChunk$CacheOnce");var ctor=type.getDeclaredConstructor(NoiseChunk.class,DensityFunction.class);ctor.setAccessible(true);
        var cache=(DensityFunction)ctor.newInstance(owner,compiledOperand?DensityCompiler.compile(input,false,false,false):input);leaf.cache=cache;
        var output=compile?DensityCompiler.compile(cache,false,false,true):cache;
        if(compile&&(!DensityCompiler.isCompiled(output)||!(cache instanceof CacheOnceAccess)))throw new AssertionError("cache once stayed opaque");
        return new Fixture(owner,leaf,cache,output);
    }
    private static Field field(Object object,String name)throws Exception{var f=object.getClass().getDeclaredField(name);f.setAccessible(true);return f;}
    private static Object get(Object object,String name)throws Exception{return field(object,name).get(object);}
    private static void set(Object object,String name,Object value)throws Exception{field(object,name).set(object,value);}
    private static void equal(double a,double b){if(Double.doubleToRawLongBits(a)!=Double.doubleToRawLongBits(b))throw new AssertionError("once raw bits differ");}
    private static void array(double[] a,double[] b){if(a==null||b==null){if(a!=b)throw new AssertionError("array null differs");return;}if(a.length!=b.length)throw new AssertionError("array length differs");for(int i=0;i<a.length;i++)equal(a[i],b[i]);}
    private static void state(Fixture a,Fixture b)throws Exception{
        for(var name:List.of("lastCounter","lastArrayCounter"))if(!get(a.cache,name).equals(get(b.cache,name)))throw new AssertionError("counter differs "+name);
        equal((Double)get(a.cache,"lastValue"),(Double)get(b.cache,"lastValue"));array((double[])get(a.cache,"lastArray"),(double[])get(b.cache,"lastArray"));
        if(!a.leaf.trace.equals(b.leaf.trace))throw new AssertionError("delegate/provider order differs "+a.leaf.trace+" / "+b.leaf.trace);
        for(var name:List.of("interpolationCounter","arrayInterpolationCounter","arrayIndex","inCellX"))if(!get(a.owner,name).equals(get(b.owner,name)))throw new AssertionError("owner changed "+name);
    }
    private static String error(Runnable action){try{action.run();return null;}catch(RuntimeException e){return e.getClass().getName()+(e instanceof IndexOutOfBoundsException?"":":"+e.getMessage());}}
    private static void scalar(Fixture a,Fixture b,boolean foreign)throws Exception{
        a.leaf.trace.clear();b.leaf.trace.clear();double[] av={0},bv={0};
        var ac=foreign?new DensityFunction.SinglePointContext(a.owner.blockX(),a.owner.blockY(),a.owner.blockZ()):a.owner;
        var bc=foreign?new DensityFunction.SinglePointContext(b.owner.blockX(),b.owner.blockY(),b.owner.blockZ()):b.owner;
        var ae=error(()->av[0]=a.output.compute(ac));var be=error(()->bv[0]=b.output.compute(bc));
        if(!Objects.equals(ae,be))throw new AssertionError("once scalar exception differs "+ae+" / "+be);if(ae==null)equal(av[0],bv[0]);state(a,b);
    }
    private static DensityFunction.ContextProvider provider(Fixture f,boolean fail){return new DensityFunction.ContextProvider(){
        public DensityFunction.FunctionContext forIndex(int i){f.leaf.trace.add("index:"+i);if(fail&&i==3)throw new IllegalArgumentException("once provider failure");return new DensityFunction.SinglePointContext(i-5,i%4,-i);}
        public void fillAllDirectly(double[] out,DensityFunction value){
            if(value!=f.leaf)throw new AssertionError("native provider function identity lost");
            f.leaf.trace.add("fill:"+out.length);for(int i=0;i<out.length;i++)out[i]=value.compute(forIndex(i));
        }
    };}
    private static void bulk(Fixture a,Fixture b,int length,boolean fail)throws Exception{
        a.leaf.trace.clear();b.leaf.trace.clear();double[] av=new double[length],bv=new double[length];Arrays.fill(av,-91);Arrays.fill(bv,-91);
        var ae=error(()->a.output.fillArray(av,provider(a,fail)));var be=error(()->b.output.fillArray(bv,provider(b,fail)));
        if(!Objects.equals(ae,be))throw new AssertionError("once bulk exception differs "+ae+" / "+be);array(av,bv);state(a,b);
        if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("once bulk scratch leaked");
    }
    private static long pair(ServerLevel level,net.minecraft.resources.ResourceKey<NoiseGeneratorSettings> key,int salt,boolean compiledOperand)throws Exception{
        var a=fixture(level,key,salt,false,false);var b=fixture(level,key,salt,true,compiledOperand);var both=List.of(a,b);long checks=0;
        scalar(a,b,false);checks++; // Native counter zero hits default zero without invoking the child.
        for(long counter:new long[]{1,2,Long.MAX_VALUE,Long.MIN_VALUE,0,-1})for(int x=-32;x<32;x++){
            for(var f:both){set(f.owner,"interpolationCounter",counter);set(f.owner,"inCellX",x);}
            scalar(a,b,false);scalar(a,b,true);scalar(a,b,false);checks+=3;
        }
        for(double value:EDGES){
            for(var f:both){set(f.owner,"interpolationCounter",77L);set(f.cache,"lastCounter",77L);set(f.cache,"lastValue",value);}
            scalar(a,b,false);checks++;
        }
        // Array precedence over scalar values, including raw NaN and bounds failure.
        for(var f:both){set(f.cache,"lastArray",EDGES.clone());set(f.cache,"lastArrayCounter",55L);set(f.owner,"arrayInterpolationCounter",55L);}
        for(int index=-1;index<=EDGES.length;index++){
            for(var f:both)set(f.owner,"arrayIndex",index);scalar(a,b,false);checks++;
        }
        for(var f:both){set(f.cache,"lastArray",null);set(f.owner,"interpolationCounter",101L);set(f.owner,"inCellX",17);}
        scalar(a,b,false);scalar(a,b,false);checks+=2; // Failure published the counter, repeat hits old value.
        for(var f:both){f.leaf.reentrant=true;set(f.owner,"interpolationCounter",102L);set(f.owner,"inCellX",5);set(f.cache,"lastValue",.25);}
        scalar(a,b,false);checks++;
        for(var f:both)f.leaf.reentrant=false;
        for(int length:new int[]{0,1,8,32,257})for(boolean fail:new boolean[]{false,true}){
            for(var f:both)set(f.owner,"arrayInterpolationCounter",(Long)get(f.owner,"arrayInterpolationCounter")+1);
            bulk(a,b,length,fail);checks+=length;
            bulk(a,b,length,fail);checks+=length; // Repeat array hit ignores even an unknown provider.
        }
        return checks;
    }
    static void run(ServerLevel level){
        try{
            long before=DensityCompiler.boundCacheOnceNodes(),checks=0;
            for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END))for(boolean child:new boolean[]{false,true})checks+=pair(level,key,0,child);
            try(var workers=Executors.newFixedThreadPool(4)){
                var jobs=new ArrayList<Future<Long>>();for(int salt=1;salt<=8;salt++){int value=salt;jobs.add(workers.submit(()->pair(level,NoiseGeneratorSettings.OVERWORLD,value,(value&1)==0)));}
                for(var job:jobs)checks+=job.get(30,TimeUnit.SECONDS);
            }
            if(DensityCompiler.boundCacheOnceNodes()<before+14)throw new AssertionError("once binding coverage missing");
            System.out.println("ABTO_CACHE_ONCE_COMPILER_PASS comparisons="+checks+" native_oracle=true raw_bits=true counter_before_failure=true array_precedence=true reentrant=true provider_identity=true parallel_bindings=8");
        }catch(Exception e){throw new AssertionError("cache once parity",e);}
    }
}
