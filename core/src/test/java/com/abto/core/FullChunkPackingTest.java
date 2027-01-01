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
        var packed=Compression.compress(raw);
        var frame=new byte[33+packed.length];
        frame[32]=3;
        System.arraycopy(packed,0,frame,33,packed.length);
        return Recovery.decode(frame);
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
}
