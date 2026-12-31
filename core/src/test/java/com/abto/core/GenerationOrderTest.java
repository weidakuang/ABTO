package com.abto.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class GenerationOrderTest {
    private record Pos(int x,int z){}
    @Test void completeColoringSeparatesAllConflictingNeighbors(){
        for(var order:GenerationOrder.values()){
            int n=order==GenerationOrder.TILED_V3?4:3;assertEquals(n,order.period());
            var ranks=new HashSet<Integer>();for(int x=0;x<n;x++)for(int z=0;z<n;z++)ranks.add(order.rank(x,z));
            assertEquals(n*n,ranks.size());for(int i=0;i<n*n;i++)assertTrue(ranks.contains(i));
            for(int x=-30;x<=30;x++)for(int z=-30;z<=30;z++){
                assertEquals(order.rank(x,z),order.rank(x+n,z-n));
                for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)if(dx!=0||dz!=0)assertNotEquals(order.rank(x,z),order.rank(x+dx,z+dz));
            }
        }
    }
    @Test void v1RemainsExactAndV2HasSmallerDecorationClosure(){
        for(int x:new int[]{Integer.MIN_VALUE,Integer.MAX_VALUE,-4,-1,0,1,4})for(int z:new int[]{Integer.MIN_VALUE,Integer.MAX_VALUE,-7,-1,0,1,7})
            assertEquals(Math.floorMod(x,3)*3+Math.floorMod(z,3),GenerationOrder.ROW_MAJOR_V1.rank(x,z));
        for(int x=-3;x<3;x++)for(int z=-3;z<3;z++){
            assertEquals(108,closure(GenerationOrder.ROW_MAJOR_V1,x,z).size());
            assertEquals(84,closure(GenerationOrder.COMPACT_V2,x,z).size());
        }
    }
    @Test void tiledClosureBoundsAcrossAllOffsets() {
        for(int x=-2;x<2;x++)for(int z=-2;z<2;z++){
            int expected=x==0?(z==0?48:50):(z==0?51:52);
            assertEquals(expected,closure(GenerationOrder.TILED_V3,x,z).size());
            assertEquals(96,noise(x,z,1));
            assertEquals(320,noise(x,z,9));
            assertEquals((x==0?36:40)*(z==0?40:44),noise(x,z,32));
        }
    }
    private int noise(int x,int z,int side) {
        var sources=new HashSet<Pos>();var cells=new HashSet<Pos>();
        for(int i=0;i<side;i++)for(int j=0;j<side;j++)sources.addAll(closure(GenerationOrder.TILED_V3,x+i,z+j));
        for(var p:sources)for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)cells.add(new Pos(p.x+i,p.z+j));
        return cells.size();
    }
    private Set<Pos> closure(GenerationOrder order,int x,int z){
        var seen=new HashSet<Pos>();var queue=new ArrayDeque<Pos>();
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)queue.add(new Pos(x+dx,z+dz));
        while(!queue.isEmpty()){
            var p=queue.removeFirst();if(!seen.add(p))continue;
            for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
                var next=new Pos(p.x+dx,p.z+dz);
                if(order.rank(next.x,next.z)<order.rank(p.x,p.z))queue.addLast(next);
            }
        }
        return seen;
    }
}
