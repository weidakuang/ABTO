package com.abto.core;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReliefTileTest {
    @Test void scratchReuseMatchesScalarAcrossBordersAndNegativeCoordinates(){
        var tile=new ReliefTerrain.Tile();
        int[] a=new int[8],b=new int[8];
        int[] origins={-29999984,-128,-112,-80,-64,-48,-32,-16,0,16,32,48,64,80,29999968};
        for(long seed:new long[]{0,-1,731,Long.MIN_VALUE,Long.MAX_VALUE}){
            var field=new ReliefTerrain(seed);
            for(int ox:origins)for(int oz:origins){
                tile.prepare(field,ox,oz);
                for(int i=0;i<256;i++){
                    int x=ox+(i&15),z=oz+(i>>4),top=16+i;
                    assertEquals(Double.doubleToLongBits(field.soil(x,z)),Double.doubleToLongBits(tile.soil(i)));
                    int n=field.openings(x,z,top,a);
                    assertEquals(n,tile.openings(i,top,b));
                    assertTrue(Arrays.equals(a,0,n,b,0,n));
                }
            }
        }
        assertThrows(IllegalArgumentException.class,()->tile.prepare(new ReliefTerrain(0),1,0));
    }
}
