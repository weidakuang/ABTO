package com.abto.core;

import java.io.IOException;
import java.util.Arrays;

public final class Correction {
    private Correction() {}
    private static final int DIGEST=32,CHALLENGE=32;
    public static byte[] compress(Snapshot verified,byte[] changes) throws IOException {
        if(changes.length<2*DIGEST||changes.length>Snapshot.MAX_BYTES
                ||!verified.hasDigest(Arrays.copyOf(changes,DIGEST)))throw new IOException("wrong correction baseline");
        return Compression.compressSuffix(changes,DIGEST,DIGEST,6);
    }
    public static byte[] encode(Proof.Context context,byte[] packed){
        if(context.revision()!=1||packed.length==0||packed.length>Snapshot.MAX_BYTES)throw new IllegalArgumentException("correction size or revision");
        byte[] wire=new byte[CHALLENGE+packed.length];
        System.arraycopy(context.challenge(),0,wire,0,CHALLENGE);
        System.arraycopy(packed,0,wire,CHALLENGE,packed.length);
        return wire;
    }
    public static void writeMetadata(java.io.DataOutputStream out,Snapshot baseline,Snapshot target)throws IOException{
        if(baseline.samePart(target,0)){out.writeByte(0);return;}
        byte[] value=target.part(0),prior=baseline.part(0);
        if(value==null||value.length>2*1024*1024)throw new IOException("metadata length");
        if(prior!=null&&prior.length==value.length&&value.length>=64){
            int changes=0;
            for(int i=0;i<value.length;i++)if((prior[i]^=value[i])!=0)changes++;
            if(changes<value.length/4){out.writeByte(2);Binary.bytes(out,prior);return;}
        }
        out.writeByte(1);Binary.bytes(out,value);
    }
    public static byte[] readMetadata(java.io.DataInputStream in,Snapshot baseline)throws IOException{
        int mode=in.readUnsignedByte();
        if(mode==0)return null;
        if(mode>2)throw new IOException("metadata mode");
        byte[] value=Binary.bytes(in,2*1024*1024);
        if(mode==2){
            byte[] prior=baseline.part(0);
            if(prior==null||prior.length!=value.length||value.length<64)throw new IOException("metadata delta length");
            for(int i=0;i<value.length;i++)value[i]^=prior[i];
        }
        return value;
    }
    private static void check(byte[] wire)throws IOException{
        if(wire.length<=CHALLENGE||wire.length>Snapshot.MAX_BYTES+CHALLENGE)throw new IOException("correction length");
    }
    public static Proof.Context context(Protocol.Config config,long request,Proof.Context previous,byte[] wire)throws IOException {
        check(wire);
        if(previous.revision()!=0||request!=previous.request()||request<=0)throw new IOException("correction state");
        return Protocol.offer(config,request,previous.dimension(),previous.x(),previous.z(),1,Arrays.copyOf(wire,CHALLENGE));
    }
    public static byte[] expand(Snapshot verified,byte[] wire)throws IOException {
        check(wire);
        if(wire.length<=CHALLENGE+DIGEST)throw new IOException("missing target");
        byte[] prefix=Arrays.copyOf(verified.digest(),2*DIGEST);
        System.arraycopy(wire,CHALLENGE,prefix,DIGEST,DIGEST);
        return Compression.decompress(wire,CHALLENGE+DIGEST,wire.length-CHALLENGE-DIGEST,Snapshot.MAX_BYTES,prefix);
    }
}
