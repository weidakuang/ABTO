package com.abto.core;

import java.io.IOException;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StrictStreamTest {
    private final Protocol.Config config=new Protocol.Config(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),
            Proof.randomKey(),new byte[32],"{}");
    private static long pos(int x,int z){return (x&0xffffffffL)|((long)z<<32);}
    private static List<Long> positions(int radius,int x,int z){
        var result=new ArrayList<Long>();
        for(int pair:ChunkDemand.stationaryOrder(radius))
            result.add(pos(x+(pair>>>8)-radius-1,z+(pair&255)-radius-1));
        return result;
    }
    @Test void everyRadiusMaintainsStationaryPriority(){
        for(int r=2;r<=32;r++){
            var actual=positions(r,-1874300,793);
            assertEquals((2*r+3)*(2*r+3),new HashSet<>(actual).size());
            var expected=new ArrayList<>(actual);
            expected.sort(ChunkDemand.priority(-1874300,793,0.0,0.0));
            assertEquals(expected,actual);
        }
        assertThrows(IllegalArgumentException.class,()->ChunkDemand.stationaryOrder(33));
    }
    @Test void consecutiveRequestsIncludeFullWindows()throws IOException{
        for(int n:new int[]{0,1,2,3,4,16,255,256}){
            var d=new ChunkDemand(68,"minecraft:overworld",positions(32,-593,-381).subList(90,90+n));
            byte[] body=d.encodeAround(config,-593,-381);
            assertEquals(d,ChunkDemand.decode(config,body));
            if(n>=4)assertTrue(body.length<d.encode(config).length);
            body[body.length-33]^=1;
            assertThrows(IOException.class,()->ChunkDemand.decode(config,body));
        }
    }
    @Test void movingAndSparseWindowsRoundTrip()throws IOException{
        var random=new Random(2616);
        for(int i=0;i<100;i++){
            var list=positions(22,-882352,-12034);
            list.removeIf(v->random.nextBoolean());
            list=new ArrayList<>(list.subList(0,256));
            if(i%2==0)list.sort(ChunkDemand.priority(-882352,-12034,random.nextDouble(),-.3));
            var d=new ChunkDemand(1+i,"example:other",list);
            byte[] encoded=d.encodeAround(config,-882352,-12034);
            assertEquals(d,ChunkDemand.decode(config,encoded));
            assertTrue(encoded.length<=d.encode(config).length);
        }
        var far=new ChunkDemand(777,"example:other",List.of(1L,2L,3L,Long.MIN_VALUE));
        assertArrayEquals(far.encode(config),far.encodeAround(config,2,22));
    }
    private final Snapshot baseline=new Snapshot(Map.of(0,new byte[]{4,5}));
    private final Proof.Context old=Protocol.offer(config,344,"example:dim",-800,56,0,Proof.randomKey());
    private final Proof.Context next=Protocol.offer(config,344,"example:dim",-800,56,1,Proof.randomKey());
    private byte[] changes(int n){
        byte[] data=new byte[64+n];new Random(266).nextBytes(data);
        System.arraycopy(baseline.digest(),0,data,0,32);return data;
    }
    @Test void correctionReconstitutesExactVerifiedBytes()throws IOException{
        for(int n:new int[]{0,5,100,4096,20000}){
            byte[] data=changes(n);
            byte[] body=Correction.encode(next,Correction.compress(baseline,data));
            var decoded=Correction.context(config,old.request(),old,body);
            assertArrayEquals(next.encode(),decoded.encode());
            assertArrayEquals(data,Correction.expand(baseline,body));
        }
    }
    @Test void rejectsMisdirectedCorrections()throws IOException{
        byte[] data=changes(20);
        byte[] body=Correction.encode(next,Correction.compress(baseline,data));
        assertThrows(IOException.class,()->Correction.context(config,345,old,body));
        assertThrows(IOException.class,()->Correction.context(config,344,next,body));
        assertThrows(IllegalArgumentException.class,()->Correction.encode(old,body));
        data[0]^=1;
        assertThrows(IOException.class,()->Correction.compress(baseline,data));
    }
    @Test void correctionRejectsShortAndTrailingStreams()throws IOException{
        byte[] body=Correction.encode(next,Correction.compress(baseline,changes(256)));
        for(int n:new int[]{0,31,32,33,body.length-1,body.length+1})
            assertThrows(IOException.class,()->Correction.expand(baseline,Arrays.copyOf(body,n)));
        assertThrows(IOException.class,()->Correction.expand(baseline,Correction.encode(next,Compression.compress(new byte[31]))));
    }
}
