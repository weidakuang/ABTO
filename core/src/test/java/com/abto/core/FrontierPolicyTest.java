package com.abto.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FrontierPolicyTest {
    @Test void permitsOnlyRingsNeededByOutstandingWork(){
        var p=new FrontierPolicy(22,0);
        assertEquals(5,p.radius());
        assertTrue(p.begin(1000,100));
        for(int i=0;i<71;i++)p.record(7);
        p.record(11);
        for(int i=0;i<928;i++)p.record(20);
        assertEquals(10,p.advance());
        assertFalse(p.begin(1000,200));
        assertTrue(p.begin(999,300));
        for(int i=0;i<999;i++)p.record(2);
        assertEquals(10,p.advance());
        assertTrue(p.begin(72,400));
        assertEquals(22,p.advance());
    }
    @Test void restoresForMotionChangesOrStagnation(){
        var p=new FrontierPolicy(22,0);
        assertTrue(p.restore(22,2,true,1));
        assertTrue(p.restore(22,1,false,1));
        assertTrue(p.restore(19,1,true,1));
        assertFalse(p.restore(22,1,true,1));
        assertTrue(p.begin(600,2_000_000_000L));
        assertTrue(p.begin(599,5_000_000_000L));
        assertFalse(p.restore(22,1,true,10_000_000_000L));
        assertFalse(p.begin(599,10_500_000_000L));
        assertTrue(p.restore(22,1,true,11_000_000_000L));
    }
    @Test void restoresForOutOfRangeCoordinatesAndSmallViews(){
        assertThrows(IllegalArgumentException.class,()->new FrontierPolicy(9,0));
        assertThrows(IllegalArgumentException.class,()->new FrontierPolicy(33,0));
        var p=new FrontierPolicy(32,0);
        assertTrue(p.begin(90,0));
        for(int i=0;i<90;i++)p.record(5000);
        assertEquals(32,p.advance());
    }
}
