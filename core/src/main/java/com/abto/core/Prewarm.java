package com.abto.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Authenticated generation hint; never an installation permission or a chunk proof. */
public final class Prewarm {
    private static final byte[] PURPOSE;
    static{try{PURPOSE=MessageDigest.getInstance("SHA-256").digest("ABTO/prewarm/v1".getBytes(StandardCharsets.US_ASCII));}catch(Exception e){throw new ExceptionInInitializerError(e);}}
    private Prewarm(){}
    public static byte[] encode(Protocol.Config config,String dimension,int x,int z){
        var context=Protocol.offer(config,1,dimension,x,z,-1,Proof.randomKey());
        return Binary.write(out->{Binary.bytes(out,Protocol.encodeOffer(context));out.write(Proof.create(config.key(),context,PURPOSE));});
    }
    public static Proof.Context decode(Protocol.Config config,byte[] data)throws IOException{
        var in=Binary.input(data);var context=Protocol.decodeOffer(config,1,Binary.bytes(in,512));
        byte[] mac=new byte[32];in.readFully(mac);Binary.end(in);
        if(context.revision()!=-1||Math.abs((long)context.x())>1875000||Math.abs((long)context.z())>1875000||!Proof.verify(config.key(),context,PURPOSE,mac))throw new IOException("invalid prewarm authentication/context");
        return context;
    }
    public static boolean canAdopt(Protocol.Config early,Protocol.Config play){
        return early.player().equals(play.player())&&early.world().equals(play.world())&&early.generator().equals(play.generator())&&MessageDigest.isEqual(early.fingerprint(),play.fingerprint());
    }
}
