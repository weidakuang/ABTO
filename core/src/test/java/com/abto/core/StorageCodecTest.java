package com.abto.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StorageCodecTest {
    private static long entry(int i,int id) {
        return ((long)id<<12)|((i&15)<<8)|(i&240)|(i>>>8);
    }
    private static Snapshot initial() {
        var bytes=new byte[4096*4+128];
        java.util.Arrays.fill(bytes,4096*4,bytes.length,(byte)35);
        return new Snapshot(Map.of(1,bytes));
    }
    @Test void localBlockRoundTripAndBounds() throws Exception {
        var random=new Random(171L);
        for(int size:new int[]{1,128,128_000,1_100_000}) {
            byte[] data=new byte[size];
            random.nextBytes(data);
            var packed=LocalPacking.pack(data);
            assertArrayEquals(data,LocalPacking.unpack(packed));
            assertThrows(IOException.class,()->LocalPacking.unpack(Arrays.copyOf(packed,packed.length-1)));
            ByteBuffer.wrap(packed).putInt(size+1);
            assertThrows(IOException.class,()->LocalPacking.unpack(packed));
            ByteBuffer.wrap(packed).putInt(Snapshot.MAX_BYTES+1);
            assertThrows(IOException.class,()->LocalPacking.unpack(packed));
        }
        assertThrows(IOException.class,()->LocalPacking.unpack(new byte[4]));
        assertThrows(IllegalArgumentException.class,()->LocalPacking.pack(new byte[0]));
    }
    private static int varSize(long number){
        int n=1;
        while((number>>>=7)!=0)n++;
        return n;
    }
    @Test void paletteMatchesDetachedCanonicalBytes() throws Exception {
        var r=new Random(199L);
        var base=initial();
        for(int cardinality:new int[]{1,2,3,16,63,64}){
            for(int step:new int[]{1,3,16,127,2048,4095}){
                long[] changes=new long[4096];int count=0;
                byte[] result=base.part(1);
                for(int pos=0;pos<4096;pos+=step){
                    int state=256+r.nextInt(cardinality);
                    ByteBuffer.wrap(result).putInt(4*pos,state);
                    changes[count++]=entry(pos,state);
                }
                byte[] record=SectionPatch.encode(0,changes,count);
                var palette=new LinkedHashSet<Long>();
                int nativeSize=8+varSize(count);
                for(int i=0;i<count;i++){
                    nativeSize+=varSize(changes[i]);
                    palette.add(changes[i]>>>12);
                }
                int localSize=2+varSize(count)+palette.stream().mapToInt(StorageCodecTest::varSize).sum();
                int scale=1;
                while(scale<palette.size())scale*=2;
                localSize+=1+(count-1)*varSize((long)(step-1)*scale);
                if(localSize>=nativeSize){
                    assertNull(record);
                    continue;
                }
                assertNotNull(record);
                assertEquals(localSize,record.length);
                var seen=new BitSet();var parts=new HashMap<Integer,byte[]>();
                SectionPatch.apply(record,1,1000,base,seen,parts);
                assertArrayEquals(result,parts.get(1));
                assertArrayEquals(initial().part(1),base.part(1));
                assertThrows(IOException.class,()->SectionPatch.apply(record,1,1000,base,seen,parts));
            }
        }
    }
    @Test void nativeFallbackAndInvalidInput() {
        long[] many=new long[65];
        for(int i=0;i<many.length;i++)many[i]=entry(i,i);
        assertNull(SectionPatch.encode(0,many,many.length));
        assertThrows(IllegalArgumentException.class,()->SectionPatch.encode(0,new long[]{entry(1,1),entry(0,1)},2));
        assertThrows(IllegalArgumentException.class,()->SectionPatch.encode(0,new long[]{entry(0,1),entry(0,2)},2));
        assertThrows(IllegalArgumentException.class,()->SectionPatch.encode(0,new long[0],0));
        var base=initial();
        for(var bad:new byte[][]{
            {0,1,1,0}, {0,1,1,0,0,0}, {1,1,1,1,0}, {0,1,1,10,0}, {0,2,2,1,1,0,0},
            {0,1,1,1,-128,32}, {0,2,1,1,-1,31,0}, {0,3,3,1,2,3,3,0,0},
            {0,-127,0,1,0,0}, {0,-128,-128,-128,-128,8,1,0,0}, {0,0,1,0,0}, {0,1,0,0}
        }){
            var seen=new BitSet();var parts=new HashMap<Integer,byte[]>();
            assertThrows(IOException.class,()->SectionPatch.apply(bad,1,10,base,seen,parts));
            assertTrue(seen.isEmpty());assertTrue(parts.isEmpty());
        }
    }
    @Test void compressedCacheHonorsScopeAndBudget() throws Exception {
        var config=new Protocol.Config(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),Proof.randomKey(),Proof.randomKey(),"{}");
        var a=Protocol.offer(config,1,"minecraft:overworld",1,0,0,Proof.randomKey());
        var b=Protocol.offer(config,2,"minecraft:overworld",2,0,0,Proof.randomKey());
        var c=Protocol.offer(config,3,"minecraft:overworld",3,0,0,Proof.randomKey());
        var cache=new VerifiedCache(2,2048);
        cache.bind("A",config);
        var snapshot=initial();
        cache.remember(a,snapshot);cache.remember(b,snapshot);
        assertTrue(cache.bytes()>0 && cache.bytes()<=2048);
        assertFalse(cache.hasHint("B",config,a));
        assertTrue(cache.hasHint("A",config,a));
        assertTrue(cache.restore(a).sameContent(snapshot));
        cache.remember(c,snapshot);
        assertNull(cache.restore(b));
        assertTrue(cache.lookup(a,snapshot.digest()).sameContent(snapshot));
        assertNull(cache.lookup(a,new byte[32]));
        long bytes=cache.bytes();
        cache.remember(a,cache.restore(a));
        assertEquals(bytes,cache.bytes());
        cache.bind("B",config);
        assertNull(cache.restore(c));assertEquals(0,cache.bytes());
        cache.bindAuthority(config);cache.remember(a,snapshot);
        assertTrue(cache.take(a).sameContent(snapshot));assertEquals(0,cache.bytes());
        var tiny=new VerifiedCache(100,16);
        tiny.bindAuthority(config);tiny.remember(a,snapshot);
        assertEquals(0,tiny.bytes());assertNull(tiny.restore(a));
    }
    @Test void relocationOnlyOutsideBothViews() {
        assertFalse(FrontierPolicy.disjoint(0,0,46,46,22));
        assertTrue(FrontierPolicy.disjoint(0,0,-47,0,22));
        assertTrue(FrontierPolicy.disjoint(0,0,0,128,22));
        assertFalse(FrontierPolicy.disjoint(0,0,-200,0,8));
        assertTrue(FrontierPolicy.disjoint(Integer.MIN_VALUE,0,Integer.MAX_VALUE,0,32));
    }
}
