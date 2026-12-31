package com.abto.core;

import java.io.IOException;
import java.util.Arrays;

public final class Correction {
    private Correction() {}
    private static final int DIGEST=32,CHALLENGE=32;
    public static byte[] compress(Snapshot verified,byte[] changes) throws IOException {
        if(changes.length<2*DIGEST||changes.length>Snapshot.MAX_BYTES
                ||!verified.hasDigest(Arrays.copyOf(changes,DIGEST)))throw new IOException("wrong correction baseline");
        return Compression.compress(changes,DIGEST,changes.length-DIGEST,6);
    }
    public static byte[] encode(Proof.Context context,byte[] packed){
        if(context.revision()!=1||packed.length==0||packed.length>Snapshot.MAX_BYTES)throw new IllegalArgumentException("correction size or revision");
        byte[] wire=new byte[CHALLENGE+packed.length];
        System.arraycopy(context.challenge(),0,wire,0,CHALLENGE);
        System.arraycopy(packed,0,wire,CHALLENGE,packed.length);
        return wire;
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
        var changes=Compression.decompress(wire,CHALLENGE,wire.length-CHALLENGE,Snapshot.MAX_BYTES,verified.digest());
        if(changes.length<2*DIGEST)throw new IOException("missing target");
        return changes;
    }
}
