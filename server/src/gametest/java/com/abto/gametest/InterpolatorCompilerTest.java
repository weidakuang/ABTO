package com.abto.gametest;

import com.abto.minecraft.density.*;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;

/** Unmodified native compute/fill are the oracle, including context identity. */
final class InterpolatorCompilerTest {
    private static volatile double sink;
    private static final DensityFunctions.BeardifierOrMarker EMPTY=new DensityFunctions.BeardifierOrMarker(){
        public double compute(DensityFunction.FunctionContext c){return 0;}
        public double minValue(){return 0;}public double maxValue(){return 0;}
    };
    private static Field field(Class<?> type,String name)throws Exception{var f=type.getDeclaredField(name);f.setAccessible(true);return f;}
    private static void set(NoiseChunk owner,String name,Object value)throws Exception{field(NoiseChunk.class,name).set(owner,value);}
    private static Object get(NoiseChunk owner,String name)throws Exception{return field(NoiseChunk.class,name).get(owner);}
    private static void equal(double a,double b){if(Double.doubleToRawLongBits(a)!=Double.doubleToRawLongBits(b))throw new AssertionError("interpolation raw bits differ "+a+" / "+b);}
    private record Fixture(NoiseChunk owner,DensityFunction nativeFunction,DensityFunction original,DensityFunction compiled,int length){ }
    private static Fixture fixture(ServerLevel level,net.minecraft.resources.ResourceKey<NoiseGeneratorSettings> key,long seed)throws Exception{
        return fixture(level,key,seed,false);
    }
    private static final class ObservedNoiseChunk extends NoiseChunk {
        final List<DensityFunction> calls=new ArrayList<>();
        ObservedNoiseChunk(RandomState state,NoiseGeneratorSettings settings){super(1,state,-1024,2048,settings.noiseSettings(),EMPTY,settings,(x,y,z)->new Aquifer.FluidStatus(63,Blocks.WATER.defaultBlockState()),Blender.empty());}
        @Override public void fillAllDirectly(double[] output,DensityFunction function){calls.add(function);super.fillAllDirectly(output,function);}
    }
    private static Fixture fixture(ServerLevel level,net.minecraft.resources.ResourceKey<NoiseGeneratorSettings> key,long seed,boolean observed)throws Exception{
        var settings=level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();
        var noise=settings.noiseSettings();var state=RandomState.create(level.registryAccess(),key,seed);
        var owner=observed?new ObservedNoiseChunk(state,settings):new NoiseChunk(1,state,-1024,2048,noise,EMPTY,settings,(x,y,z)->new Aquifer.FluidStatus(63,Blocks.WATER.defaultBlockState()),Blender.empty());
        var ctor=NoiseChunk.NoiseInterpolator.class.getDeclaredConstructor(NoiseChunk.class,DensityFunction.class);ctor.setAccessible(true);
        var source=new DensityFunction.SimpleFunction(){
            public double compute(DensityFunction.FunctionContext c){if(c.blockX()==17)throw new IllegalArgumentException("interpolator delegate failure");return c.blockX()*.013+c.blockY()*.07-c.blockZ()*.003;}
            public double minValue(){return -1e8;}public double maxValue(){return 1e8;}
            public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
        };
        var nativeFunction=(DensityFunction)ctor.newInstance(owner,source);
        var original=nativeFunction.abs().square();var compiled=DensityCompiler.compile(original);
        if(!DensityCompiler.isCompiled(compiled)||!(nativeFunction instanceof CompiledInterpolator))throw new AssertionError("interpolator fast entry not bound");
        set(owner,"interpolating",true);set(owner,"fillingCell",true);
        return new Fixture(owner,nativeFunction,original,compiled,noise.getCellWidth()*noise.getCellWidth()*noise.getCellHeight());
    }
    private static void corners(Fixture f,double[] values)throws Exception{
        var type=NoiseChunk.NoiseInterpolator.class;
        double[][] a=(double[][])field(type,"slice0").get(f.nativeFunction),b=(double[][])field(type,"slice1").get(f.nativeFunction);
        a[0][0]=values[0];b[0][0]=values[1];a[0][1]=values[2];b[0][1]=values[3];
        a[1][0]=values[4];b[1][0]=values[5];a[1][1]=values[6];b[1][1]=values[7];
        var select=type.getDeclaredMethod("selectCellYZ",int.class,int.class);select.setAccessible(true);select.invoke(f.nativeFunction,0,0);
    }
    static void run(ServerLevel level){
        try{
            long before=DensityCompiler.boundInterpolatorNodes(),checks=0;
            double[] edges={0.0,-0.0,1,-1,.123456789,-.987654321,Double.MIN_VALUE,-Double.MIN_VALUE,Double.MAX_VALUE,-Double.MAX_VALUE,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NaN,Double.longBitsToDouble(0x7ff8000000000012L)};
            for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END))for(long seed:new long[]{0,42,-1}){
                var f=fixture(level,key,seed);var random=new SplittableRandom(seed);
                for(int turn=0;turn<32;turn++){
                    double[] values=new double[8];for(int i=0;i<8;i++)values[i]=turn<edges.length?edges[(turn+i)%edges.length]:random.nextDouble(-10,10);
                    corners(f,values);
                    // Forward, reverse and shuffled rows, repeating X/Y after a
                    // cell change, plus out-of-range native forIndex behavior.
                    for(int j=0;j<f.length*2;j++){
                        int index=j<f.length?j:random.nextInt(-f.length,f.length*2);
                        var context=f.owner.forIndex(index);equal(f.original.compute(context),f.compiled.compute(context));checks++;
                    }
                    for(int size:new int[]{0,1,f.length-1,f.length,f.length+7}){
                        double[] a=new double[size],b=new double[size];
                        String ea=fill(f.original,a,f.owner);var index=get(f.owner,"arrayIndex");String eb=fill(f.compiled,b,f.owner);
                        if(!Objects.equals(ea,eb))throw new AssertionError("native fill exception changed key="+key+" turn="+turn+" length="+size+" native="+ea+" compiled="+eb);
                        if(!index.equals(get(f.owner,"arrayIndex")))throw new AssertionError("partial fill owner state changed");
                        for(int i=0;i<size;i++){equal(a[i],b[i]);checks++;}
                    }
                }
                var other=new DensityFunction.SinglePointContext(-12,43,71);
                equal(f.original.compute(other),f.compiled.compute(other));checks++;
                try{f.compiled.compute(new DensityFunction.SinglePointContext(17,0,0));throw new AssertionError("delegate exception swallowed");}catch(IllegalArgumentException expected){}
                var trace=new ArrayList<DensityFunction>();
                var provider=new DensityFunction.ContextProvider(){
                    public DensityFunction.FunctionContext forIndex(int i){return new DensityFunction.SinglePointContext(i-9,i,i+4);}
                    public void fillAllDirectly(double[] output,DensityFunction function){trace.add(function);for(int i=0;i<output.length;i++)output[i]=function.compute(forIndex(i));}
                };
                for(boolean filling:new boolean[]{true,false}){
                    set(f.owner,"fillingCell",filling);
                    double[] a=new double[19],b=new double[19];f.original.fillArray(a,provider);var expected=List.copyOf(trace);trace.clear();f.compiled.fillArray(b,provider);
                    if(!expected.equals(trace))throw new AssertionError("external provider function identity changed");trace.clear();
                    for(int i=0;i<a.length;i++){equal(a[i],b[i]);checks++;}
                    if(!filling){field(NoiseChunk.NoiseInterpolator.class,"value").setDouble(f.nativeFunction,-.789);equal(f.original.compute(f.owner),f.compiled.compute(f.owner));checks++;}
                }
                set(f.owner,"interpolating",false);
                for(boolean filling:new boolean[]{true,false}){
                    set(f.owner,"fillingCell",filling);
                    String a=error(()->f.original.compute(f.owner)),b=error(()->f.compiled.compute(f.owner));
                    if(a==null||!a.equals(b))throw new AssertionError("outside interpolation exception changed");
                }
                set(f.owner,"interpolating",true);set(f.owner,"fillingCell",true);
                corners(f,new double[]{-.71,.93,.28,-.19,.83,-.57,.16,.39});
                if(seed==-1)benchmark(f,key.toString());
            }
            if(DensityCompiler.boundInterpolatorNodes()<before+9)throw new AssertionError("interpolation binding coverage missing");
            var observed=fixture(level,NoiseGeneratorSettings.OVERWORLD,0,true);corners(observed,new double[]{-.71,.93,.28,-.19,.83,-.57,.16,.39});
            var owner=(ObservedNoiseChunk)observed.owner;double[] a=new double[observed.length],b=new double[observed.length];
            observed.original.fillArray(a,owner);var calls=List.copyOf(owner.calls);owner.calls.clear();observed.compiled.fillArray(b,owner);
            if(calls.isEmpty()||!calls.equals(owner.calls))throw new AssertionError("owner subclass provider identity changed");
            for(int i=0;i<a.length;i++)equal(a[i],b[i]);
            System.out.println("ABTO_INTERPOLATOR_COMPILER_PASS checks="+checks+" fixtures=9 raw_bits=true cell_invalidation=true external_provider_identity=true owner_subclass_fallback=true invalid_state_fallback=true partial_arrays=true");
        }catch(Exception e){throw new RuntimeException("native interpolator parity",e);}
    }
    private static String fill(DensityFunction f,double[] out,DensityFunction.ContextProvider p){return error(()->{f.fillArray(out,p);return 0;});}
    private static String error(java.util.function.DoubleSupplier action){
        try{action.getAsDouble();return null;}catch(RuntimeException e){
            // HotSpot may omit messages for repeatedly thrown implicit bounds
            // exceptions. Compare type, partial output and owner state instead.
            return e.getClass().getName()+(e instanceof ArrayIndexOutOfBoundsException?"":":"+e.getMessage());
        }
    }
    private static void benchmark(Fixture f,String dimension){
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();if(!bean.isCurrentThreadCpuTimeSupported())throw new AssertionError("CPU timing unavailable");if(!bean.isThreadCpuTimeEnabled())bean.setThreadCpuTimeEnabled(true);
        long[][] times=new long[2][9];var variants=new DensityFunction[]{f.original,f.compiled};double[] out=new double[f.length];
        for(int round=-32;round<9;round++)for(int turn=0;turn<2;turn++){
            int kind=(turn+round)&1;long start=bean.getCurrentThreadCpuTime();double sum=0;
            for(int repeat=0;repeat<512;repeat++){variants[kind].fillArray(out,f.owner);sum+=out[repeat%out.length];}sink=sum;
            if(round>=0)times[kind][round]=bean.getCurrentThreadCpuTime()-start;
        }
        Arrays.sort(times[0]);Arrays.sort(times[1]);
        System.out.println("ABTO_INTERPOLATOR_COST dimension="+dimension+" cells=512 points_per_cell="+out.length+" native_cpu_ns="+times[0][4]+" compiled_cpu_ns="+times[1][4]+" warmups=32 samples=9 excludes_noise_generation=true");
    }
}
