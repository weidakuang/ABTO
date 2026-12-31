package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;

/** Disabled injection executes the original native loop as an independent oracle. */
final class InterpolatorArrayTest {
    private static final DensityFunctions.BeardifierOrMarker EMPTY=new DensityFunctions.BeardifierOrMarker(){
        public double compute(DensityFunction.FunctionContext c){return 0;}
        public double minValue(){return 0;}public double maxValue(){return 0;}
    };
    private static Field field(Class<?> type,String name)throws Exception{var f=type.getDeclaredField(name);f.setAccessible(true);return f;}
    private static void set(NoiseChunk c,String name,Object value)throws Exception{field(NoiseChunk.class,name).set(c,value);}
    private static NoiseChunk owner(ServerLevel level,net.minecraft.resources.ResourceKey<NoiseGeneratorSettings> key,long seed)throws Exception{
        var settings=level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();
        return new NoiseChunk(1,RandomState.create(level.registryAccess(),key,seed),-1024,2048,settings.noiseSettings(),EMPTY,settings,(x,y,z)->new Aquifer.FluidStatus(63,Blocks.WATER.defaultBlockState()),Blender.empty());
    }
    @SuppressWarnings("unchecked") private static List<NoiseChunk.NoiseInterpolator> list(NoiseChunk c)throws Exception{return (List<NoiseChunk.NoiseInterpolator>)field(NoiseChunk.class,"interpolators").get(c);}
    private static void append(NoiseChunk c)throws Exception{var ctor=NoiseChunk.NoiseInterpolator.class.getDeclaredConstructor(NoiseChunk.class,DensityFunction.class);ctor.setAccessible(true);ctor.newInstance(c,DensityFunctions.zero());}
    private static long checks,nanPayloadDifferences;
    private static void compare(NoiseChunk a,NoiseChunk b)throws Exception{
        for(String name:List.of("inCellX","inCellY","inCellZ","interpolationCounter")){
            if(!field(NoiseChunk.class,name).get(a).equals(field(NoiseChunk.class,name).get(b)))throw new AssertionError("owner state changed: "+name);checks++;
        }
        var aa=list(a);var bb=list(b);if(aa.size()!=bb.size())throw new AssertionError("list size");
        for(int i=0;i<aa.size();i++)for(String name:List.of("noise000","noise001","noise010","noise011","noise100","noise101","noise110","noise111","valueXZ00","valueXZ10","valueXZ01","valueXZ11","valueZ0","valueZ1","value")){
            var f=field(NoiseChunk.NoiseInterpolator.class,name);
            double expected=f.getDouble(aa.get(i)),actual=f.getDouble(bb.get(i));
            if(Double.doubleToRawLongBits(expected)!=Double.doubleToRawLongBits(actual)){
                // Java leaves NaN payload selection unspecified. Never relax finite
                // values, signed zero, infinities, or whether the result is NaN.
                if(Double.isNaN(expected)&&Double.isNaN(actual))nanPayloadDifferences++;
                else throw new AssertionError("native raw bits changed: "+name+" expected="+Long.toHexString(Double.doubleToRawLongBits(expected))+" actual="+Long.toHexString(Double.doubleToRawLongBits(actual)));
            }checks++;
        }
    }
    private static void initialize(NoiseChunk c,int turn,double[] edges)throws Exception{
        for(String name:List.of("cellStartBlockX","cellStartBlockY","cellStartBlockZ"))set(c,name,turn%2==0?Integer.MAX_VALUE:Integer.MIN_VALUE);
        set(c,"interpolationCounter",turn%2==0?Long.MAX_VALUE:Long.MIN_VALUE);
        int i=turn;
        for(var item:list(c))for(String name:List.of("noise000","noise001","noise010","noise011","noise100","noise101","noise110","noise111"))field(NoiseChunk.NoiseInterpolator.class,name).setDouble(item,edges[i++%edges.length]);
    }
    private static final class ObservedList extends ArrayList<NoiseChunk.NoiseInterpolator>{
        int iterators,forEachCalls;
        ObservedList(Collection<NoiseChunk.NoiseInterpolator> c){super(c);}
        @Override public Iterator<NoiseChunk.NoiseInterpolator> iterator(){iterators++;return super.iterator();}
        @Override public void forEach(Consumer<? super NoiseChunk.NoiseInterpolator> c){forEachCalls++;super.forEach(c);}
    }
    static void run(ServerLevel level){
        try{
            boolean expectedLoaded=Boolean.getBoolean("abto.experimentalInterpolatorArrays")
                ||Boolean.getBoolean("abto.diagnosticKeepDisabledInterpolatorMixin");
            boolean ownerLoaded=Arrays.stream(NoiseChunk.class.getDeclaredFields()).anyMatch(f->f.getName().equals("abto$useInterpolationArrays"));
            boolean entryLoaded=com.abto.minecraft.density.InterpolatorUpdateAccess.class.isAssignableFrom(NoiseChunk.NoiseInterpolator.class);
            if(ownerLoaded!=expectedLoaded||entryLoaded!=expectedLoaded)throw new AssertionError("interpolator array mixin load gate");
            System.out.println("ABTO_INTERPOLATOR_LOAD_GATE_PASS loaded="+expectedLoaded+" owner_and_entry=true");
            if(!expectedLoaded)return; // Enabled-mode run exercises the original arithmetic oracle below.
            long bindings=DensityCompiler.boundInterpolatorArrays();
            double[] edges={0.0,-0.0,1,-1,.25,.37,-.123456789,Double.MIN_VALUE,-Double.MIN_VALUE,Double.MAX_VALUE,-Double.MAX_VALUE,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.longBitsToDouble(0x7ff8000000000012L)};
            for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END))for(long seed:new long[]{0,42,-1}){
                var a=owner(level,key,seed);var b=owner(level,key,seed);
                set(a,"abto$useInterpolationArrays",false);set(b,"abto$useInterpolationArrays",true);
                for(int turn=0;turn<32;turn++){
                    if(turn==16){append(a);append(b);}
                    initialize(a,turn,edges);initialize(b,turn,edges);
                    for(int i=0;i<edges.length;i++){
                        int pos=i%2==0?Integer.MAX_VALUE:Integer.MIN_VALUE;
                        a.updateForY(pos,edges[i]);b.updateForY(pos,edges[i]);compare(a,b);
                        a.updateForX(pos,edges[(i+3)%edges.length]);b.updateForX(pos,edges[(i+3)%edges.length]);compare(a,b);
                        a.updateForZ(pos,edges[(i+7)%edges.length]);b.updateForZ(pos,edges[(i+7)%edges.length]);compare(a,b);
                    }
                    var oldA=new ArrayList<Object>();var oldB=new ArrayList<Object>();
                    for(var item:list(a))oldA.add(field(NoiseChunk.NoiseInterpolator.class,"slice0").get(item));
                    for(var item:list(b))oldB.add(field(NoiseChunk.NoiseInterpolator.class,"slice0").get(item));
                    a.swapSlices();b.swapSlices();
                    for(int i=0;i<oldA.size();i++){
                        if(field(NoiseChunk.NoiseInterpolator.class,"slice1").get(list(a).get(i))!=oldA.get(i)||field(NoiseChunk.NoiseInterpolator.class,"slice1").get(list(b).get(i))!=oldB.get(i))throw new AssertionError("native slice identity changed");checks++;
                    }
                }
                // Non-native list implementations must retain iterator/forEach behavior.
                var la=new ObservedList(list(a));var lb=new ObservedList(list(b));set(a,"interpolators",la);set(b,"interpolators",lb);
                a.updateForY(5,.5);b.updateForY(5,.5);a.updateForX(6,.6);b.updateForX(6,.6);a.updateForZ(7,.7);b.updateForZ(7,.7);a.swapSlices();b.swapSlices();
                if(la.iterators!=3||lb.iterators!=3||la.forEachCalls!=1||lb.forEachCalls!=1)throw new AssertionError("custom list behavior bypassed");compare(a,b);
                set(a,"interpolators",new ArrayList<NoiseChunk.NoiseInterpolator>());set(b,"interpolators",new ArrayList<NoiseChunk.NoiseInterpolator>());
                a.updateForZ(-17,.2);b.updateForZ(-17,.2);compare(a,b);
                list(a).add(null);list(b).add(null);
                for(var c:List.of(a,b)){try{c.updateForZ(21,.3);throw new AssertionError("null native element accepted");}catch(NullPointerException expected){}}
                if(!field(NoiseChunk.class,"interpolationCounter").get(a).equals(field(NoiseChunk.class,"interpolationCounter").get(b)))throw new AssertionError("exception state changed");
            }
            if(DensityCompiler.boundInterpolatorArrays()<bindings+27)throw new AssertionError("array loop not exercised or append not refreshed");
            System.out.println("ABTO_INTERPOLATOR_ARRAY_PASS comparisons="+checks+" dimensions=3 seeds=3 original_loops=true non_nan_raw_bits=true nan_classification=true nan_payload_differences="+nanPayloadDifferences+" append=true custom_list_fallback=true exceptions=true");
        }catch(Exception e){throw new RuntimeException("interpolator arrays",e);}
    }
}
