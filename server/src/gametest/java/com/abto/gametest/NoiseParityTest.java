package com.abto.gametest;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

/** Compare against original class-file resources, loaded without the Mixin transformer. */
public final class NoiseParityTest {
    private static final String PREFIX="net.minecraft.world.level.levelgen.synth.";
    private static final class OriginalClasses extends ClassLoader {
        OriginalClasses(){super(NoiseParityTest.class.getClassLoader());}
        @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException {
            if(!List.of("ImprovedNoise","PerlinNoise","SimplexNoise","NoiseUtils").contains(name.substring(name.lastIndexOf('.')+1))||!name.startsWith(PREFIX))
                return super.loadClass(name,resolve);
            Class<?> type=findLoadedClass(name);
            if(type==null)try(var stream=getParent().getResourceAsStream(name.replace('.','/')+".class")) {
                if(stream==null)throw new ClassNotFoundException(name);
                byte[] bytes=stream.readAllBytes();type=defineClass(name,bytes,0,bytes.length);
            }catch(IOException error){throw new ClassNotFoundException(name,error);}
            if(resolve)resolveClass(type);return type;
        }
    }
    private static RandomSource random(long seed,boolean modern){return modern?new XoroshiroRandomSource(seed):new LegacyRandomSource(seed);}
    private static void equal(double expected,double actual,String context) {
        if(Double.doubleToLongBits(expected)!=Double.doubleToLongBits(actual))
            throw new AssertionError(context+": "+Double.toHexString(expected)+" != "+Double.toHexString(actual));
    }
    public static void run(GameTestHelper test) {
        try {
            var original=new OriginalClasses();var oldImproved=original.loadClass(PREFIX+"ImprovedNoise");var oldPerlin=original.loadClass(PREFIX+"PerlinNoise");
            if(Arrays.stream(ImprovedNoise.class.getDeclaredFields()).noneMatch(f->f.getName().contains("FLAT_SIMPLEX_GRAD"))
                ||Arrays.stream(oldImproved.getDeclaredFields()).anyMatch(f->f.getName().contains("FLAT_SIMPLEX_GRAD")))
                throw new AssertionError("parity must compare transformed and untransformed classes");
            Method oldNoise=oldImproved.getMethod("noise",double.class,double.class,double.class,double.class,double.class);
            Method oldDerivative=oldImproved.getMethod("noiseWithDerivative",double.class,double.class,double.class,double[].class);
            Method oldCreate=oldPerlin.getMethod("create",RandomSource.class,int.class,DoubleList.class);
            Method oldValue=oldPerlin.getMethod("getValue",double.class,double.class,double.class);
            Method oldLegacyValue=oldPerlin.getMethod("getValue",double.class,double.class,double.class,double.class,double.class);
            Method oldWrap=oldPerlin.getMethod("wrap",double.class);
            double[] edges={0.0,-0.0,1.0,-1.0,Math.nextDown(1.0),Math.nextUp(-1.0),-30000000.0,30000000.0,
                -16777216.0,16777216.0,Integer.MIN_VALUE,Integer.MAX_VALUE,0x1.0p70,-0x1.0p70,
                0x1.0p88,-0x1.0p88,Double.MAX_VALUE,-Double.MAX_VALUE,Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY};
            long comparisons=0;
            for(double edge:edges){equal((double)oldWrap.invoke(null,edge),PerlinNoise.wrap(edge),"wrap edge");comparisons++;}
            for(boolean modern:new boolean[]{false,true})for(long seed:new long[]{0,1,42,-1,Long.MIN_VALUE,Long.MAX_VALUE}) {
                var optimized=new ImprovedNoise(random(seed,modern));var reference=oldImproved.getConstructor(RandomSource.class).newInstance(random(seed,modern));
                var amplitudes=new DoubleArrayList(new double[]{1,0,1,.25,0,1});
                var perlin=PerlinNoise.create(random(seed,modern),-7,amplitudes);
                var referencePerlin=oldCreate.invoke(null,random(seed,modern),-7,amplitudes);
                var coords=new SplittableRandom(seed);double[] derivativeA=new double[3],derivativeB=new double[3];
                for(int i=0;i<16384;i++) {
                    double x=i<edges.length?edges[i]:coords.nextDouble(-30000000,30000000);
                    double y=coords.nextDouble(-2048,2048),z=coords.nextDouble(-30000000,30000000);
                    double scale=i%3==0?0.0:i%3==1?.125:1.3,limit=i%2==0?0.0:.7;
                    equal((double)oldNoise.invoke(reference,x,y,z,scale,limit),optimized.noise(x,y,z,scale,limit),"improved "+seed+"/"+i);
                    equal((double)oldValue.invoke(referencePerlin,x,y,z),perlin.getValue(x,y,z),"octaves "+seed+"/"+i);
                    equal((double)oldLegacyValue.invoke(referencePerlin,x,y,z,scale,limit),perlin.getValue(x,y,z,scale,limit),"legacy octaves "+seed+"/"+i);
                    equal((double)oldWrap.invoke(null,x),PerlinNoise.wrap(x),"wrap "+seed+"/"+i);comparisons+=4;
                    if(i<1024) {
                        Arrays.fill(derivativeA,0);Arrays.fill(derivativeB,0);
                        equal((double)oldDerivative.invoke(reference,x,y,z,derivativeA),optimized.noiseWithDerivative(x,y,z,derivativeB),"derivative result");
                        for(int axis=0;axis<3;axis++)equal(derivativeA[axis],derivativeB[axis],"derivative axis");comparisons+=4;
                    }
                }
            }
            commonOctaves(oldCreate,oldValue);
            PerlinOctaveBenchmark.run();
            System.out.println("ABTO_NOISE_PARITY_PASS comparisons="+comparisons+" bitwise=true original_class_files=true random_sources=2 seeds=6");test.succeed();
        }catch(Throwable error){throw new RuntimeException("noise parity",error);}
    }
    private static final class CustomPerlin extends PerlinNoise {
        CustomPerlin(){super(new XoroshiroRandomSource(19),com.mojang.datafixers.util.Pair.of(-2,new DoubleArrayList(new double[]{1,1})),true);}
        @Override public double getValue(double x,double y,double z,double scale,double fudge){return 123.0+x;}
    }
    private static void commonOctaves(Method create,Method sample)throws Exception {
        boolean loaded=java.util.Arrays.stream(PerlinNoise.class.getDeclaredMethods()).anyMatch(m->m.getName().contains("abto$sampleOctaves"));
        if(loaded!=Boolean.getBoolean("abto.experimentalPerlinOctaves"))throw new AssertionError("Perlin experiment load gate differs from requested mode");
        System.out.println("ABTO_PERLIN_LOAD_GATE_PASS loaded="+loaded);
        if(Boolean.getBoolean("abto.experimentalPerlinOctaves")&&!com.abto.minecraft.C2meGeneration.compatible())throw new AssertionError("common octaves inactive");
        long checks=0;
        for(int octave:new int[]{-1074,-1023,-30,-7,0,30,1023,1024,Integer.MIN_VALUE,Integer.MAX_VALUE}){
            var weights=new DoubleArrayList(new double[]{1,0,.25,-.125,0,1});
            var nativeWeights=new DoubleArrayList(weights);
            var fast=PerlinNoise.create(new XoroshiroRandomSource(42),octave,weights);
            var oracle=create.invoke(null,new XoroshiroRandomSource(42),octave,nativeWeights);
            for(int phase=0;phase<4;phase++){
                // Native sampler retains the list, not a constructor-time value copy.
                weights.set(2,phase==1?-0.0:phase==2?1.0:.25);nativeWeights.set(2,weights.getDouble(2));
                if(phase==2){weights.ensureCapacity(100);nativeWeights.ensureCapacity(100);}
                if(phase==3){weights.trim();nativeWeights.trim();}
                for(double x:new double[]{-0.0,0.0,-30000000,30000000,.125,-1.5,Double.MAX_VALUE,Double.NEGATIVE_INFINITY,Double.NaN}){
                    equal((double)sample.invoke(oracle,x,23.75,-.375),fast.getValue(x,23.75,-.375),"common mutable/extreme octave "+octave+"/"+phase);checks++;
                }
            }
            weights.size(2);nativeWeights.size(2);
            Throwable expected=null,actual=null;
            try{sample.invoke(oracle,1.0,2.0,3.0);}catch(java.lang.reflect.InvocationTargetException e){expected=e.getCause();}
            try{fast.getValue(1.0,2.0,3.0);}catch(Throwable e){actual=e;}
            if(expected==null||actual==null||expected.getClass()!=actual.getClass())throw new AssertionError("shrunken live list semantics changed");checks++;
        }
        equal(128.0,new CustomPerlin().getValue(5.0,2.0,3.0),"subclass dispatch");checks++;
        var calls=new ArrayList<Integer>();
        var custom=new DoubleArrayList(new double[]{1,0,.5,1}){
            @Override public double getDouble(int i){calls.add(i);return super.getDouble(i);}
        };
        var sampler=PerlinNoise.create(new XoroshiroRandomSource(7),-6,custom);
        calls.clear();double expected=sampler.getValue(1,2,3,0,0);var order=List.copyOf(calls);
        calls.clear();equal(expected,sampler.getValue(1,2,3),"custom amplitude list");if(!calls.equals(order))throw new AssertionError("custom amplitude getter bypassed");checks++;
        System.out.println("ABTO_PERLIN_COMMON_PASS comparisons="+checks+" enabled="+Boolean.getBoolean("abto.experimentalPerlinOctaves")+" live_amplitudes=true subclass_dispatch=true custom_list=true overflow=true");
    }
}
