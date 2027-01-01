package com.abto.core;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FeatureGraphTest {
    record Pos(int x,int z) {}
    private void walk(GenerationOrder order,FeatureGraph graph,int x,int z,boolean features,Set<Pos> seen) {
        int r=features?2:1;
        int mask=graph==null?-1:graph.mask(x,z,features);
        for(int u=-r;u<=r;u++)for(int v=-r;v<=r;v++){
            boolean allowed=(u!=0||v!=0)&&(!features||order.rank(x+u,z+v)<order.rank(x,z));
            if((mask&FeatureGraph.bit(u,v))==0)continue;
            if(graph!=null)assertTrue(allowed);
            if(allowed&&seen.add(new Pos(x+u,z+v)))walk(order,graph,x+u,z+v,true,seen);
        }
    }
    @Test void allDependentDecoratorsPreservedAcrossNegativeAndPositiveTiles(){
        for(var order:GenerationOrder.values()){
            var graph=new FeatureGraph(order);
            for(int x=-order.period();x<order.period();x++)for(int z=-order.period();z<order.period();z++){
                for(boolean features:new boolean[]{true,false}){
                    var dense=new HashSet<Pos>();
                    var reduced=new HashSet<Pos>();
                    // The native light step has its own center's FEATURES as a prerequisite.
                    if(!features){
                        walk(order,null,x,z,true,dense);
                        walk(order,graph,x,z,true,reduced);
                    }
                    walk(order,null,x,z,features,dense);
                    walk(order,graph,x,z,features,reduced);
                    assertEquals(dense,reduced,order+" "+x+" "+z+" "+features);
                }
            }
        }
    }
}
