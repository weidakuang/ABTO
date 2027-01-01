package com.abto.core;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReliefTerrainTest {
    private static final ReliefTerrain.Depth SAMPLE=(x,z)->.3*Math.sin(x*.009)+.45*Math.cos(z*.007);

    @Test void independentColumnsMatchAcrossChunkBoundariesAndNegativeCoordinates(){
        for(long seed:new long[]{0,42,Long.MIN_VALUE,Long.MAX_VALUE}){
            var field=new ReliefTerrain(seed);
            var separate=new ReliefTerrain(seed);
            for(int u:new int[]{-1874980,-8192,-1,0,1,65536,1874980})for(int v:new int[]{-1,0,1,8192}){
                int x=u*16,z=v*16;
                int[] bulk=field.heights(SAMPLE,x,z);
                for(int i=255;i>=0;i--){
                    int a=x+(i&15),b=z+(i>>4);
                    assertEquals(separate.height(SAMPLE,a,b),bulk[i]);
                    assertTrue(bulk[i]>=8&&bulk[i]<=286);
                }
            }
        }
        assertThrows(IllegalArgumentException.class,()->new ReliefTerrain(1).heights(SAMPLE,1,0));
    }
    @Test void cavesAreBoundedAndDoNotBreakTheUnderwaterRoof(){
        var a=new ReliefTerrain(9017);
        int[] gaps=new int[8];int caves=0, entrances=0, intersections=0;
        for(int x=-256;x<256;x+=2)for(int z=-256;z<256;z+=2){
            int y=a.height(SAMPLE,x,z);
            Arrays.fill(gaps,Integer.MIN_VALUE);
            int length=a.openings(x,z,y,gaps);
            assertTrue(length%2==0&&length<=gaps.length);
            assertTrue(a.floor(x,z)>=-64&&a.floor(x,z)<=-60&&a.slate(x,z)>=0&&a.slate(x,z)<=7);
            for(int i=0;i<length;i+=2){
                assertTrue(gaps[i]>a.floor(x,z)&&gaps[i+1]>=gaps[i]&&gaps[i+1]<=y);
                if(i>0)assertTrue(gaps[i]>gaps[i-1]+1);
                if(y<65)assertTrue(gaps[i+1]<=y-4);
                if(gaps[i+1]==y)entrances++;
                if(gaps[i+1]-gaps[i]>=15)intersections++;
                caves++;
            }
        }
        assertTrue(caves>10000&&intersections>100&&entrances>0);
    }
    @Test void sampleCountAndSeedSensitivity(){
        var a=new ReliefTerrain(1);var b=new ReliefTerrain(2);
        int[] calls={0};
        int[] one=a.heights((x,z)->{calls[0]++;return .22;},-32,-16);
        assertEquals(9,calls[0]);
        assertFalse(Arrays.equals(one,b.heights((x,z)->.22,-32,-16)));
        assertArrayEquals(one,new ReliefTerrain(1).heights((x,z)->.22,-32,-16));
    }
}
