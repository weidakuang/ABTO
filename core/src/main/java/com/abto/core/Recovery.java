package com.abto.core;

import java.io.IOException;
import java.util.Arrays;

public final class Recovery {
    private Recovery(){}
    public static final int REVISION=2;
    private static final int NONCE=32;
    public static byte[] encode(Proof.Context context,Snapshot snapshot){
        if(context.revision()!=REVISION||context.request()<=0)throw new IllegalArgumentException("recovery context");
        byte[] raw=snapshot.encode();
        byte[] packed=Compression.compress(raw,3);
        boolean compressed=packed.length<raw.length;
        var payload=compressed?packed:raw;
        byte[] wire=new byte[NONCE+1+payload.length];
        System.arraycopy(context.challenge(),0,wire,0,NONCE);
        wire[NONCE]=(byte)(compressed?1:0);
        System.arraycopy(payload,0,wire,NONCE+1,payload.length);
        return wire;
    }
    private static void check(byte[] wire)throws IOException{
        if(wire.length<=NONCE+1||wire.length>Snapshot.MAX_BYTES+NONCE+1||(wire[NONCE]!=0&&wire[NONCE]!=1))
            throw new IOException("invalid recovery length or encoding");
    }
    public static Proof.Context context(Protocol.Config config,long id,Proof.Context previous,byte[] wire)throws IOException{
        check(wire);
        if(id<=0||id!=previous.request()||(previous.revision()!=0&&previous.revision()!=1))throw new IOException("invalid recovery state");
        return Protocol.offer(config,id,previous.dimension(),previous.x(),previous.z(),REVISION,Arrays.copyOf(wire,NONCE));
    }
    public static Snapshot decode(byte[] wire)throws IOException{
        check(wire);
        return Snapshot.decode(wire[NONCE]==1?Compression.decompress(wire,NONCE+1,wire.length-NONCE-1,Snapshot.MAX_BYTES,null)
            :Arrays.copyOfRange(wire,NONCE+1,wire.length));
    }
}
