package com.abto.gametest;

import java.lang.management.ManagementFactory;
import java.util.*;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

/** Same object and ImprovedNoise implementation; specialize only the common octave entry. */
final class PerlinOctaveBenchmark {
    private static volatile double sink;
    static void run(){
        if(!Boolean.getBoolean("abto.experimentalPerlinOctaves"))return;
        var bean=ManagementFactory.getThreadMXBean();bean.setThreadCpuTimeEnabled(true);
        for(long seed:new long[]{0,42}){
            var noise=PerlinNoise.create(new XoroshiroRandomSource(seed),-7,new DoubleArrayList(new double[]{1,0,1,.5,.25,1}));
            var random=new SplittableRandom(seed);double[][] points=new double[1024][3];
            for(var point:points){point[0]=random.nextDouble(-30000000,30000000);point[1]=random.nextDouble(-64,320);point[2]=random.nextDouble(-30000000,30000000);}
            long[][] samples=new long[2][9];
            for(int round=-16;round<9;round++)for(int turn=0;turn<2;turn++){
                int variant=Math.floorMod(round+turn,2);double sum=0;long start=bean.getCurrentThreadCpuTime();
                for(int pass=0;pass<16;pass++)for(var p:points)sum+=variant==0?noise.getValue(p[0],p[1],p[2],0.0,0.0):noise.getValue(p[0],p[1],p[2]);
                sink=sum;if(round>=0)samples[variant][round]=(bean.getCurrentThreadCpuTime()-start)/16;
            }
            for(var row:samples)Arrays.sort(row);
            System.out.println("ABTO_PERLIN_COMMON_COST seed="+seed+" points=1024 warmups=16 samples=9 native_cpu_ns="+samples[0][4]+" common_cpu_ns="+samples[1][4]);
        }
    }
}
