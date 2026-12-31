package com.abto.core;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChunkDemandTest {
    private static Protocol.Config config(){return new Protocol.Config(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),Proof.randomKey(),new byte[32],"{}");}
    private static long pos(int x,int z){return (x&0xffffffffL)|((long)z<<32);}
    @Test void movementCannotPutFarTerrainAheadOfUrgentCorners(){
        var moving=ChunkDemand.priority(0,0,1,0);
        assertTrue(moving.compare(pos(-3,-3),pos(4,0))<0);
        assertTrue(moving.compare(pos(-16,16),pos(17,0))<0);
        assertTrue(moving.compare(pos(3,0),pos(-3,0))<0);
        var stationary=ChunkDemand.priority(-100,20,0,0);
        assertTrue(stationary.compare(pos(-100,20),pos(-99,20))<0);
        assertTrue(stationary.compare(pos(-103,20),pos(-97,23))<0);
        assertTrue(stationary.compare(pos(-103,23),pos(-96,20))<0);
    }
    @Test void boundedBatchPreservesOrderAndSignedCoordinates()throws Exception {
        var c=config();var positions=java.util.stream.LongStream.range(0,256).map(i->((i-128)<<32)|((i-17)&0xffffffffL)).boxed().toList();
        var request=new ChunkDemand(7,"minecraft:overworld",positions);
        assertEquals(request,ChunkDemand.decode(c,request.encode(c)));
        assertTrue(request.encode(c).length<=ChunkDemand.MAX_BYTES);
        assertThrows(IllegalArgumentException.class,()->new ChunkDemand(0,"minecraft:overworld",List.of()));
        assertThrows(IllegalArgumentException.class,()->new ChunkDemand(1,"minecraft:overworld",List.of(2L,2L)));
        assertThrows(IllegalArgumentException.class,()->new ChunkDemand(1,"minecraft:overworld",java.util.stream.LongStream.range(0,257).boxed().toList()));
        assertThrows(java.io.IOException.class,()->ChunkDemand.decode(c,new byte[ChunkDemand.MAX_BYTES+1]));
    }
    @Test void tamperingAndCrossSessionReplayFailBeforeHintsAreUsed()throws Exception {
        var c=config();var request=new ChunkDemand(1,"minecraft:overworld",List.of(1L,9L));var encoded=request.encode(c);
        for(int i:new int[]{0,8,encoded.length-33,encoded.length-1}){var changed=encoded.clone();changed[i]^=1;assertThrows(java.io.IOException.class,()->ChunkDemand.decode(c,changed));}
        var otherSession=new Protocol.Config(UUID.randomUUID(),c.player(),c.world(),c.key(),c.fingerprint(),c.generator());
        var otherPlayer=new Protocol.Config(c.session(),UUID.randomUUID(),c.world(),c.key(),c.fingerprint(),c.generator());
        var otherWorld=new Protocol.Config(c.session(),c.player(),UUID.randomUUID(),c.key(),c.fingerprint(),c.generator());
        for(var other:List.of(otherSession,otherPlayer,otherWorld))assertThrows(java.io.IOException.class,()->ChunkDemand.decode(other,encoded));
    }
    @Test void compactCoordinatesAndFullRangeFallback()throws Exception {
        var c=config();
        for(int x:new int[]{0,-65536,65536,Integer.MIN_VALUE+8,Integer.MAX_VALUE-7}){
            var entries=new ArrayList<Long>();
            for(int a=-8;a<8;a++)for(int b=-8;b<8;b++)entries.add(pos(x+a,x+b));
            var req=new ChunkDemand(1,"minecraft:overworld",entries);
            var wire=req.encode(c);
            assertEquals(8+4+19+4+8+255*2+32,wire.length);
            assertEquals(req,ChunkDemand.decode(c,wire));
            for(int i:new int[]{35,42,43,44,wire.length-33}){
                var modified=wire.clone();modified[i]^=1;
                assertThrows(java.io.IOException.class,()->ChunkDemand.decode(c,modified));
            }
        }
        for(List<Long> list:List.of(List.<Long>of(),List.of(2L),List.of(pos(0,0),pos(-128,127)),List.of(pos(0,0),pos(128,-129)),List.of(pos(Integer.MIN_VALUE,Integer.MAX_VALUE),pos(Integer.MAX_VALUE,Integer.MIN_VALUE)))){
            var req=new ChunkDemand(2,"minecraft:the_end",list);
            assertEquals(req,ChunkDemand.decode(c,req.encode(c)));
        }
    }
}
