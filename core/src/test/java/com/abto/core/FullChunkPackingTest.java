package com.abto.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FullChunkPackingTest {
    private static final UUID ID=new UUID(3,9);
    private static final Proof.Context CONTEXT=new Proof.Context(ID,ID,ID,"minecraft:overworld",
        -3,5,1,Recovery.REVISION,new byte[32],new byte[32]);

    private static Snapshot fixture(int sections,int seed){
        Random random=new Random(seed);
        var parts=new TreeMap<Integer,byte[]>();
        parts.put(0,ByteBuffer.allocate(16).putInt(-3).putInt(5).putInt(-4).putInt(sections).array());
        for(int s=1;s<=sections;s++){
            var blocks=ByteBuffer.allocate(4096*4+12);
            for(int i=0;i<4096;i++){
                int id=s%5==0?0:s%5==1?30417:s%5==2?random.nextInt(100000)
                    :s%5==3?(i%16)*3:(i/256+((i/16)%16))%2;
                blocks.putInt(id);
            }
            blocks.putInt(8).putLong(s/3);
            parts.put(s,blocks.array());
        }
        parts.put(255,new byte[6]);
        return new Snapshot(parts);
    }
    @Test void exactIndependentRecovery()throws IOException {
        for(int size:new int[]{1,2,5,24,128}){
            var original=fixture(size,18+size);
            var wire=Recovery.encode(CONTEXT,original);
            assertEquals(3,wire[32]);
            var decoded=Recovery.decode(wire);
            assertArrayEquals(original.encode(),decoded.encode());
            assertTrue(decoded.hasDigest(original.digest()));
            assertArrayEquals(wire,Recovery.encode(CONTEXT,original));
            assertThrows(IOException.class,()->Recovery.decode(Arrays.copyOf(wire,wire.length-1)));
            assertThrows(IOException.class,()->Recovery.decode(Arrays.copyOf(wire,wire.length+1)));
            byte[] detached=original.part(1);detached[0]^=1;
            assertTrue(original.sameContent(decoded));
        }
    }
    @Test void malformedLayoutsUseGenericEnvelope()throws IOException {
        var f=fixture(4,34);
        for(var change:List.of(Map.of(1,new byte[100]),Map.of(255,new byte[3]),Map.of(0,new byte[16]),
            Map.of(2,ByteBuffer.allocate(4096*4).putInt(-1).array()))){
            var changed=f.withChanges(change,Set.of());
            var wire=Recovery.encode(CONTEXT,changed);
            assertNotEquals(3,wire[32]);
            assertTrue(Recovery.decode(wire).sameContent(changed));
        }
    }
    private static Snapshot decodeStructured(byte[] raw)throws IOException {
        return decodeStructured(raw,false);
    }
    private static Snapshot decodeStructured(byte[] raw,boolean compact)throws IOException {
        var packed=Compression.compress(raw);
        var frame=new byte[33+packed.length];
        frame[32]=(byte)(compact?4:3);
        System.arraycopy(packed,0,frame,33,packed.length);
        return Recovery.decode(frame,compact);
    }
    @Test void malformedDecisionLanesAreRejected()throws IOException {
        var frame=Recovery.encode(CONTEXT,fixture(1,29));
        var bytes=Compression.decompress(Arrays.copyOfRange(frame,33,frame.length),Snapshot.MAX_BYTES);
        for(int i=0;i<bytes.length;i++){
            var truncated=Arrays.copyOf(bytes,i);
            assertThrows(IOException.class,()->decodeStructured(truncated));
        }
        for(int offset:new int[]{0,1,17,18,31,41}){
            var invalid=bytes.clone();invalid[offset]=(byte)255;
            assertThrows(IOException.class,()->decodeStructured(invalid),"offset "+offset);
        }
        assertThrows(IOException.class,()->decodeStructured(Arrays.copyOf(bytes,bytes.length+1)));
    }
    @Test void repeatedSuffixCannotExpandPastSnapshotLimit(){
        byte[] raw=Binary.write(out->{
            out.writeByte(128);out.writeByte(16);
            out.write(new byte[12]);out.writeInt(128);
            out.write(new byte[]{(byte)0x81,(byte)0x80,4});
            out.write(new byte[65536]);out.write(new byte[127]);
        });
        assertThrows(IOException.class,()->decodeStructured(raw));
    }
    @Test void compactRecoveryIsIndependentAndOptIn()throws IOException{
        for(int size:new int[]{1,2,5,24,128}){
            var original=fixture(size,17+size);
            var compact=Recovery.encode(CONTEXT,original,true);
            var legacy=Recovery.encode(CONTEXT,original);
            assertEquals(4,compact[32]);
            assertEquals(3,legacy[32]);
            assertThrows(IOException.class,()->Recovery.decode(compact));
            assertArrayEquals(original.encode(),Recovery.decode(compact,true).encode());
            assertArrayEquals(original.encode(),Recovery.decode(legacy,true).encode());
            assertArrayEquals(compact,Recovery.encode(CONTEXT,original,true));
            assertThrows(IOException.class,()->Recovery.decode(Arrays.copyOf(compact,compact.length-1),true));
            assertThrows(IOException.class,()->Recovery.decode(Arrays.copyOf(compact,compact.length+1),true));
        }
    }

    @Test void compactPreservesHeightPaddingAndOpaqueTails()throws IOException{
        var random=new Random(8281);
        for(int words:new int[]{37,31,41}){
            var meta=ByteBuffer.allocate(20+3*304+73);
            random.nextBytes(meta.array());
            meta.putInt(12,24);meta.putInt(16,3);
            for(int i=0;i<3;i++)meta.putInt(24+304*i,i==1?words:37);
            var original=fixture(24,18).withChanges(Map.of(0,meta.array()),Set.of());
            var bytes=original.encode();
            var wire=Recovery.encode(CONTEXT,original,true);
            assertEquals(4,wire[32]);
            assertArrayEquals(bytes,Recovery.decode(wire,true).encode());
            assertArrayEquals(bytes,original.encode());
        }
    }

    @Test void compactLongGapsCollisionsAndExtremeIds()throws IOException{
        var parts=new TreeMap<Integer,byte[]>();
        parts.put(0,ByteBuffer.allocate(16).putInt(12,128).array());
        for(int i=1;i<=128;i++){
            var section=ByteBuffer.allocate(4096*4);
            for(int j=0;j<4096;j++)section.putInt(j==4095?Integer.MAX_VALUE:(i%3)*1024);
            parts.put(i,section.array());
        }
        parts.put(255,new byte[6]);
        var original=new Snapshot(parts);
        var compact=Recovery.encode(CONTEXT,original,true);
        assertEquals(4,compact[32]);
        assertArrayEquals(original.encode(),Recovery.decode(compact,true).encode());
        var bad=original.withChanges(Map.of(1,ByteBuffer.allocate(4096*4).putInt(600,-1).array()),Set.of());
        var generic=Recovery.encode(CONTEXT,bad,true);
        assertTrue(generic[32]==0||generic[32]==1);
        assertArrayEquals(bad.encode(),Recovery.decode(generic,true).encode());
    }

    @Test void compactRejectsBadGapsAndTrailingData()throws IOException{
        var original=fixture(1,33);
        var frame=Recovery.encode(CONTEXT,original,true);
        var bytes=Arrays.copyOfRange(frame,33,frame.length);
        var raw=Compression.decompress(bytes,Snapshot.MAX_BYTES);
        assertEquals(1,raw[37]); // One-byte gap stream after header, suffix and six empty lanes.
        assertEquals(0,raw[38]);
        for(int i=0;i<raw.length;i++){
            var truncated=Arrays.copyOf(raw,i);
            assertThrows(IOException.class,()->decodeStructured(truncated,true));
        }
        for(int offset:new int[]{0,1,17,18,31,37,38}){
            var invalid=raw.clone();invalid[offset]=(byte)255;
            assertThrows(IOException.class,()->decodeStructured(invalid,true),"offset "+offset);
        }
        var remainder=raw.clone();remainder[38]=1;
        assertThrows(IOException.class,()->decodeStructured(remainder,true));
        assertThrows(IOException.class,()->decodeStructured(Arrays.copyOf(raw,raw.length+1),true));
        var oversized=Binary.write(out->{
            out.writeByte(128);out.writeByte(16);out.write(new byte[12]);out.writeInt(128);
            out.write(new byte[]{(byte)0x81,(byte)0x80,4});out.write(new byte[65536]);out.write(new byte[127]);
        });
        assertThrows(IOException.class,()->decodeStructured(oversized,true));
    }

    @Test void compactRoundTripsConcurrentEncoders()throws Exception{
        var original=fixture(12,42);
        var expected=Recovery.encode(CONTEXT,original,true);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(6)){
            var tests=new ArrayList<java.util.concurrent.Future<Boolean>>();
            for(int k=0;k<72;k++){
                int seed=k;
                tests.add(pool.submit(()->{
                    var data=fixture(12,seed);
                    var compact=Recovery.encode(CONTEXT,data,true);
                    return data.sameContent(Recovery.decode(compact,true))&&Arrays.equals(expected,Recovery.encode(CONTEXT,original,true));
                }));
            }
            for(var test:tests)assertTrue(test.get());
        }
    }
}
