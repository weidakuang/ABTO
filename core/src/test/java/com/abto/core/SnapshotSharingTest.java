package com.abto.core;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SnapshotSharingTest {
    // Independent original-format writer: never invokes Snapshot.encode/digest.
    private static byte[] reference(Map<Integer,byte[]> parts)throws Exception {
        var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);
        out.writeInt(0x41425431);out.writeInt(parts.size());
        for(var e:new TreeMap<>(parts).entrySet()){
            out.writeInt(e.getKey());out.writeInt(e.getValue().length);out.write(e.getValue());
        }
        return bytes.toByteArray();
    }
    private static void verify(Map<Integer,byte[]> expected,Snapshot actual)throws Exception {
        byte[] bytes=reference(expected);
        assertArrayEquals(bytes,actual.encode());assertEquals(bytes.length,actual.size());
        assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(bytes),actual.digest());
        assertEquals(expected.keySet(),actual.keys());
        for(var e:expected.entrySet()){
            assertArrayEquals(e.getValue(),actual.part(e.getKey()));
            assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(e.getValue()),actual.partDigest(e.getKey()));
        }
    }
    @Test void frozenPartsAreCanonicalAndNeverAlias()throws Exception {
        int[] values={0,1,0x12345678,-1,Integer.MIN_VALUE};
        var labels=new byte[][]{{(byte)0xff,42},{},{0,1,2}};
        byte[] meta={81,0};
        var expected=Binary.write(out->{
            for(int v:values)out.writeInt(v);
            for(var b:labels)Binary.bytes(out,b);
        });
        var part=Snapshot.Part.encode(values,labels);
        var input=new TreeMap<Integer,Snapshot.Part>();
        input.put(0,Snapshot.Part.copyOf(meta));input.put(1,part);
        var snap=Snapshot.fromParts(input);
        input.clear();meta[0]=0;values[0]=99;labels[0][0]=0;labels[1]=null;
        part.copy()[0]=1;snap.part(1)[0]=2;
        verify(Map.of(0,new byte[]{81,0},1,expected),snap);
        assertThrows(IllegalArgumentException.class,()->Snapshot.fromParts(Map.of()));
        assertThrows(IllegalArgumentException.class,()->Snapshot.fromParts(Map.of(-1,part)));
        assertThrows(IllegalArgumentException.class,()->Snapshot.Part.encode(new int[Snapshot.MAX_BYTES/4],new byte[][]{{0}}));
        assertThrows(IllegalArgumentException.class,()->Snapshot.fromParts(Map.of(0,Snapshot.Part.copyOf(new byte[Snapshot.MAX_BYTES]),1,part)));
    }
    @Test void streamedHashAndSparseChangesMatchIndependentOriginalFormat()throws Exception {
        var random=new Random(452026);
        for(int trial=0;trial<80;trial++){
            var expected=new TreeMap<Integer,byte[]>();expected.put(Integer.MAX_VALUE,new byte[0]);
            for(int n=0;n<24;n++){var b=new byte[random.nextInt(2000)];random.nextBytes(b);expected.put(n,b);}
            var snapshot=new Snapshot(expected);verify(expected,snapshot);
            for(int step=0;step<8;step++){
                int key=random.nextInt(24);var bytes=new byte[random.nextInt(2000)];random.nextBytes(bytes);
                var before=new TreeMap<>(expected);var old=snapshot;
                var removed=Set.of((key+1)%24);var replacements=Map.of(key,bytes);
                snapshot=old.withChanges(replacements,removed);
                removed.forEach(expected::remove);expected.put(key,bytes.clone());
                Arrays.fill(bytes,(byte)0x7f);
                verify(before,old);verify(expected,snapshot);
                assertEquals(Arrays.equals(reference(before),reference(expected)),old.sameContent(snapshot));
            }
        }
    }
    @Test void sharedPartsNeverExposeWritableArrays()throws Exception {
        byte[] source={1,2,3};var original=new Snapshot(Map.of(0,source,255,new byte[6]));
        var changed=original.withChanges(Map.of(255,new byte[]{9}),Set.of());
        Arrays.fill(source,(byte)99);Arrays.fill(changed.part(0),(byte)77);
        Arrays.fill(original.part(0),(byte)66);Arrays.fill(changed.encode(),(byte)0);
        Arrays.fill(changed.digest(),(byte)0);Arrays.fill(changed.partDigest(0),(byte)0);
        assertThrows(UnsupportedOperationException.class,()->changed.keys().clear());
        verify(Map.of(0,new byte[]{1,2,3},255,new byte[6]),original);
        verify(Map.of(0,new byte[]{1,2,3},255,new byte[]{9}),changed);
        assertNull(changed.part(4));assertNull(changed.partDigest(4));
        assertTrue(original.samePart(changed,0));assertFalse(original.samePart(changed,255));
    }
    @Test void changedSnapshotsRetainSizeCountAndEmptyGuards() {
        var original=new Snapshot(Map.of(0,new byte[]{4}));
        assertThrows(IllegalArgumentException.class,()->original.withChanges(Map.of(),Set.of(0)));
        assertThrows(IllegalArgumentException.class,()->original.withChanges(Map.of(-1,new byte[0]),Set.of()));
        assertThrows(IllegalArgumentException.class,()->original.withChanges(Map.of(1,new byte[Snapshot.MAX_BYTES]),Set.of()));
        var many=new HashMap<Integer,byte[]>();for(int i=1;i<=Snapshot.MAX_PARTS;i++)many.put(i,new byte[0]);
        assertThrows(IllegalArgumentException.class,()->original.withChanges(many,Set.of()));
        assertArrayEquals(new byte[]{4},original.part(0));
    }
    @Test void concurrentUpdatesKeepAllVersionsIndependent()throws Exception {
        var base=new Snapshot(Map.of(0,new byte[]{1,2},1,new byte[]{3},255,new byte[6]));
        try(var workers=Executors.newFixedThreadPool(4)){
            var jobs=new ArrayList<Future<?>>();
            for(int i=0;i<64;i++){
                int id=i;
                jobs.add(workers.submit(()->{
                    try {
                        byte[] value={(byte)id};var child=base.withChanges(Map.of(1,value),Set.of());value[0]=99;
                        verify(Map.of(0,new byte[]{1,2},1,new byte[]{(byte)id},255,new byte[6]),child);
                        verify(Map.of(0,new byte[]{1,2},1,new byte[]{3},255,new byte[6]),base);
                    }catch(Exception error){throw new AssertionError(error);}
                }));
            }
            for(var job:jobs)job.get(10,TimeUnit.SECONDS);
        }
    }
}
