package com.abto.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GenerationGovernorTest {
    private static final long MS=1_000_000L,SECOND=1000*MS;
    @Test void loadCutsAdmissionQuicklyButNeverStopsAllGeneration(){
        var governor=new GenerationGovernor(8,35);
        assertEquals(4,governor.sample(40*MS,0));
        assertEquals(4,governor.sample(80*MS,500*MS));
        assertEquals(2,governor.sample(80*MS,SECOND));
        assertEquals(1,governor.sample(80*MS,2*SECOND));
        assertEquals(1,governor.sample(100*MS,30*SECOND));
    }
    @Test void recoveryRequiresContinuousHeadroomAndGrowsOneAtATime(){
        var governor=new GenerationGovernor(4,35);
        governor.sample(40*MS,0);governor.sample(40*MS,SECOND);
        assertEquals(1,governor.sample(20*MS,2*SECOND));
        assertEquals(1,governor.sample(30*MS,6*SECOND)); // Neutral load resets recovery.
        assertEquals(1,governor.sample(20*MS,7*SECOND));
        assertEquals(1,governor.sample(20*MS,11*SECOND));
        assertEquals(2,governor.sample(20*MS,12*SECOND));
        assertEquals(2,governor.sample(20*MS,13*SECOND));
        assertEquals(3,governor.sample(20*MS,17*SECOND));
        assertEquals(4,governor.sample(20*MS,22*SECOND));
        assertEquals(4,governor.sample(20*MS,60*SECOND));
    }
    @Test void boundariesAndInvalidSamplesDoNotRemoveTheLastWorker(){
        var governor=new GenerationGovernor(2,35);
        assertEquals(2,governor.sample(-1,0));
        assertEquals(1,governor.sample(35*MS,0));
        assertEquals(1,governor.sample(25*MS,SECOND));
        assertEquals(2,governor.sample(25*MS,6*SECOND));
        var one=new GenerationGovernor(1,35);
        assertEquals(1,one.sample(Long.MAX_VALUE,0));assertEquals(1,one.sample(0,10*SECOND));
        assertThrows(IllegalArgumentException.class,()->new GenerationGovernor(0,35));
        assertThrows(IllegalArgumentException.class,()->new GenerationGovernor(17,35));
        assertThrows(IllegalArgumentException.class,()->new GenerationGovernor(2,50));
    }
}
