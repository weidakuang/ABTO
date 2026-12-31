package com.abto.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StreamTest {
    @Test void compactAndWideFramesInterleaveAcrossEveryBoundary() throws Exception {
        var bytes=new Random(7);
        var expected=new ArrayList<Frames.Message>();
        for(long id:new long[]{0,1,65535,65536,Long.MAX_VALUE})
            for(int size:new int[]{0,1,32,1023,1024,4096}){
                var body=new byte[size];bytes.nextBytes(body);
                var message=new Frames.Message(Frames.OFFER,id,body);
                expected.add(message);
                assertEquals(size+(id<=65535&&size<1024?4:13),message.encode().length);
            }
        var wire=Binary.write(out->{for(var m:expected)out.write(m.encode());});
        for(int stride:new int[]{1,2,3,4,5,8,31,512,4096,wire.length}){
            var received=new ArrayList<Frames.Message>();var parser=new Frames(received::add);
            for(int i=0;i<wire.length;i+=stride)
                parser.accept(ByteBuffer.wrap(wire,i,Math.min(stride,wire.length-i)));
            assertFalse(parser.partial());assertEquals(expected.size(),received.size());
            for(int i=0;i<received.size();i++){
                var a=expected.get(i);var b=received.get(i);
                assertEquals(a.type(),b.type());assertEquals(a.request(),b.request());assertArrayEquals(a.body(),b.body());
            }
        }
    }
    @Test void shortHeaderEnforcesSameLimitsIncludingEmptyBodies() throws Exception {
        var seen=new ArrayList<Frames.Message>();
        var parser=new Frames(seen::add,9);
        var release=new Frames.Message(Frames.RELEASE,65535,new byte[0]).encode();
        parser.accept(ByteBuffer.wrap(release));assertFalse(parser.partial());assertEquals(1,seen.size());
        var bad=new Frames.Message(Frames.PROOF,0,new byte[1]).encode();
        assertThrows(IOException.class,()->parser.accept(ByteBuffer.wrap(bad)));
        for(int type:new int[]{0,Frames.PROOF_DETAIL+1,31})
            assertThrows(IOException.class,()->new Frames(seen::add).accept(ByteBuffer.allocate(4).putInt(0x80000000|(type<<26)).flip()));
        assertEquals(1,seen.size());
    }
    @Test void offerPreservesEntireProofContext() throws Exception {
        var c=new Protocol.Config(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),Proof.randomKey(),Proof.randomKey(),"g");
        for(String dim:List.of("minecraft:overworld","minecraft:the_nether","custom:sky"))
            for(long rev:new long[]{-1,0,1,2,Long.MAX_VALUE}){
                var a=Protocol.offer(c,98765,dim,Integer.MIN_VALUE,Integer.MAX_VALUE,rev,Proof.randomKey());
                var raw=Protocol.encodeOffer(a);
                if(dim.equals("minecraft:overworld")&&(rev==0||rev==1))assertEquals(41,raw.length);
                var b=Protocol.decodeOffer(c,a.request(),raw);
                assertArrayEquals(a.encode(),b.encode());
                assertThrows(IOException.class,()->Protocol.decodeOffer(c,a.request(),Arrays.copyOf(raw,raw.length+1)));
                assertThrows(IOException.class,()->Protocol.decodeOffer(c,a.request(),Arrays.copyOf(raw,raw.length-1)));
                raw[0]=3;assertThrows(IOException.class,()->Protocol.decodeOffer(c,a.request(),raw));
            }
    }
    private static byte[] light(int count,boolean mixed) {
        var random=new Random(298);
        return Binary.write(out->{
            for(int mask=0;mask<4;mask++){
                int words=mask<2?(count+63)/64:0;out.writeByte(words);
                for(int j=0;j<words;j++)out.writeLong(-1L >>> (64-Math.min(64,count-j*64)));
            }
            for(int channel=0;channel<2;channel++){
                out.writeByte(count);if(count>=128)out.writeByte(1);
                for(int j=0;j<count;j++){
                    out.writeByte(128);out.writeByte(16);
                    byte[] data=new byte[2048];random.nextBytes(data);
                    if(mixed){
                        Arrays.fill(data,0,128,(byte)0);
                        Arrays.fill(data,256,1024,(byte)-1);
                        System.arraycopy(data,192, data,224,32);
                    }
                    out.write(data);
                }
            }
        });
    }
    @Test void lightMatchesNativeBytesForBothChannelsAndFullHeight() throws Exception {
        for(int count:new int[]{0,1,8,26,63,64,65,127,128,130})
            for(boolean mixed:new boolean[]{true,false}){
                byte[] wire=light(count,mixed);
                var packed=LightPacking.pack(wire,130);
                if(mixed&&count>0)assertTrue(packed.length<wire.length);
                assertArrayEquals(wire,LightPacking.unpack(packed,130));
            }
    }
    @Test void lightRejectsTrailingTruncatedAndOversizedData() throws Exception {
        var nativeLight=light(1,true);var packed=LightPacking.pack(nativeLight,2);
        assertThrows(IOException.class,()->LightPacking.unpack(Arrays.copyOf(packed,packed.length-1),2));
        assertThrows(IOException.class,()->LightPacking.unpack(Arrays.copyOf(packed,packed.length+1),2));
        assertThrows(IOException.class,()->LightPacking.unpack(packed,131));
        assertThrows(IOException.class,()->LightPacking.unpack(new byte[]{0,0,0,0,2,0},1));
        assertThrows(IOException.class,()->LightPacking.unpack(new byte[]{0,0,0,0,-128,2},130));
        assertThrows(IOException.class,()->LightPacking.unpack(new byte[]{4},130));
        var invalid=new byte[22];invalid[4]=1;invalid[5]=3;
        assertThrows(IOException.class,()->LightPacking.unpack(invalid,1));
        nativeLight[21]=1;
        assertThrows(IOException.class,()->LightPacking.pack(nativeLight,2));
    }
}
