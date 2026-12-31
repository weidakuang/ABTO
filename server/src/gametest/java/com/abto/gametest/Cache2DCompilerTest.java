package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import com.abto.minecraft.mixin.Cache2DAccess;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.*;

/** Native methods are unchanged by the accessor mixin and form the oracle.
 * Separate instances prevent the compiled path from benefiting from oracle hits. */
final class Cache2DCompilerTest {
    private static final double[] EDGES={0.,-0.,1.,-1.,Double.MIN_VALUE,Double.MAX_VALUE,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NaN,Double.longBitsToDouble(0x7ffddb972d486a4fL),Double.longBitsToDouble(0xfff8000000001234L)};
    private static final class Leaf implements DensityFunction.SimpleFunction {
        final List<String> trace=new ArrayList<>();final int salt;DensityFunction cache;boolean reentrant;
        Leaf(int salt){this.salt=salt;}
        public double compute(DensityFunction.FunctionContext c){
            int x=c.blockX();trace.add("leaf:"+x+":"+c.blockY()+":"+c.blockZ());
            if(x==17)throw new IllegalArgumentException("cache child failure");
            if(reentrant&&x==5)return cache.compute(new DensityFunction.SinglePointContext(6,2,9))+1;
            return EDGES[Math.floorMod(x+salt,EDGES.length)];
        }
        public double minValue(){return Double.NEGATIVE_INFINITY;}public double maxValue(){return Double.POSITIVE_INFINITY;}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private record Fixture(Leaf leaf,DensityFunction cache,DensityFunction output){}
    private static Fixture fixture(int salt,boolean compile,boolean compiledOperand)throws Exception{
        var leaf=new Leaf(salt);var input=leaf.abs().square().halfNegative();
        var type=Class.forName("net.minecraft.world.level.levelgen.NoiseChunk$Cache2D");
        var ctor=type.getDeclaredConstructor(DensityFunction.class);ctor.setAccessible(true);
        var cache=(DensityFunction)ctor.newInstance(compiledOperand?DensityCompiler.compile(input,false):input);leaf.cache=cache;
        var output=compile?DensityCompiler.compile(cache,true):cache;
        if(compile&&(!DensityCompiler.isCompiled(output)||!(cache instanceof Cache2DAccess)))throw new AssertionError("cache stayed opaque");
        return new Fixture(leaf,cache,output);
    }
    private static Object get(Fixture f,String name)throws Exception{var field=f.cache().getClass().getDeclaredField(name);field.setAccessible(true);return field.get(f.cache());}
    private static void set(Fixture f,String name,Object value)throws Exception{var field=f.cache().getClass().getDeclaredField(name);field.setAccessible(true);field.set(f.cache(),value);}
    private static void equal(double a,double b){if(Double.doubleToRawLongBits(a)!=Double.doubleToRawLongBits(b))throw new AssertionError("cache raw bits differ "+Long.toHexString(Double.doubleToRawLongBits(a))+" / "+Long.toHexString(Double.doubleToRawLongBits(b)));}
    private static void state(Fixture a,Fixture b)throws Exception{
        if(!get(a,"lastPos2D").equals(get(b,"lastPos2D")))throw new AssertionError("cache key differs");
        equal((Double)get(a,"lastValue"),(Double)get(b,"lastValue"));
        if(!a.leaf().trace.equals(b.leaf().trace))throw new AssertionError("cache evaluation order differs "+a.leaf().trace+" / "+b.leaf().trace);
    }
    private static DensityFunction.FunctionContext context(Fixture f,int x,int y,int z){return new DensityFunction.FunctionContext(){
        public int blockX(){f.leaf().trace.add("x");return x;}public int blockY(){f.leaf().trace.add("y");return y;}public int blockZ(){f.leaf().trace.add("z");return z;}
    };}
    private static void scalar(Fixture a,Fixture b,int x,int y,int z)throws Exception{
        a.leaf().trace.clear();b.leaf().trace.clear();Throwable ae=null,be=null;double av=0,bv=0;
        try{av=a.output().compute(context(a,x,y,z));}catch(Throwable e){ae=e;}
        try{bv=b.output().compute(context(b,x,y,z));}catch(Throwable e){be=e;}
        if(ae==null&&be==null)equal(av,bv);
        else if(ae==null||be==null||ae.getClass()!=be.getClass()||!Objects.equals(ae.getMessage(),be.getMessage()))throw new AssertionError("cache exception differs",be);
        state(a,b);
    }
    private static DensityFunction.ContextProvider provider(Fixture f,boolean fail){return new DensityFunction.ContextProvider(){
        public DensityFunction.FunctionContext forIndex(int i){f.leaf().trace.add("index:"+i);if(fail&&i==3)throw new IllegalArgumentException("provider failure");return context(f,i-5,i%4,-i);}
        public void fillAllDirectly(double[] out,DensityFunction function){
            if(function!=f.leaf())throw new AssertionError("native bulk provider identity changed");
            f.leaf().trace.add("bulk:"+out.length);for(int i=0;i<out.length;i++)out[i]=function.compute(forIndex(i));
        }
    };}
    private static void bulk(Fixture a,Fixture b,int size,boolean fail)throws Exception{
        double[] av=new double[size],bv=new double[size];Arrays.fill(av,-91);Arrays.fill(bv,-91);
        a.leaf().trace.clear();b.leaf().trace.clear();Throwable ae=null,be=null;
        try{a.output().fillArray(av,provider(a,fail));}catch(Throwable e){ae=e;}
        try{b.output().fillArray(bv,provider(b,fail));}catch(Throwable e){be=e;}
        if((ae==null)!=(be==null)||ae!=null&&(ae.getClass()!=be.getClass()||!Objects.equals(ae.getMessage(),be.getMessage())))throw new AssertionError("cache bulk exception differs",be);
        for(int i=0;i<size;i++)equal(av[i],bv[i]);state(a,b);
        if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("cache bulk scratch leak");
    }
    private static long pair(int salt,boolean compiledOperand)throws Exception{
        var a=fixture(salt,false,false);var b=fixture(salt,true,compiledOperand);long checks=0;
        // Native initial sentinel is a real cache hit with its default value.
        long initial=(Long)get(a,"lastPos2D");scalar(a,b,(int)initial,37,(int)(initial>>32));checks++;
        for(int x=-64;x<128;x++)for(int repeat=0;repeat<3;repeat++){scalar(a,b,x,repeat,x/7);checks++;}
        for(double value:EDGES){
            for(var f:List.of(a,b)){set(f,"lastPos2D",ChunkPos.pack(-9,4));set(f,"lastValue",value);}
            scalar(a,b,-9,500,4);checks++;
        }
        // Native key changes before a failing delegate. A repeat hits the stale
        // value rather than invoking the failing delegate a second time.
        scalar(a,b,16,0,5);scalar(a,b,17,0,5);scalar(a,b,17,99,5);checks+=3;
        for(int size:new int[]{0,1,8,32,257})for(boolean fail:new boolean[]{false,true}){bulk(a,b,size,fail);checks+=size;}
        a.leaf().reentrant=true;b.leaf().reentrant=true;
        scalar(a,b,5,0,9);scalar(a,b,6,123,9);checks+=2;
        return checks;
    }
    static void run(){
        try{
            long before=DensityCompiler.boundCache2DNodes(),checks=pair(0,false)+pair(0,true);
            try(var workers=Executors.newFixedThreadPool(4)){
                var jobs=new ArrayList<Future<Long>>();for(int i=1;i<=16;i++){int salt=i;jobs.add(workers.submit(()->pair(salt,(salt&1)==0)));}
                for(var job:jobs)checks+=job.get(30,TimeUnit.SECONDS);
            }
            if(DensityCompiler.boundCache2DNodes()<before+18)throw new AssertionError("missing cache compilation coverage");
            System.out.println("ABTO_CACHE2D_COMPILER_PASS comparisons="+checks+" original_native_methods=true raw_bits=true initial_sentinel=true key_before_exception=true reentrant_state=true native_bulk_identity=true compiled_operand_unwrapped=true parallel_bindings=16");
        }catch(Exception e){throw new AssertionError("cache compiler parity",e);}
    }
}
