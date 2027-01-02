package com.abto.core;

import java.io.IOException;
import java.util.Arrays;

public final class Recovery {
    private Recovery(){}
    public static final int REVISION=2;
    private static final int NONCE=32, STRUCTURED=3, COMPACT=4;
    public static byte[] encode(Proof.Context context,Snapshot snapshot){
        return encode(context,snapshot,false);
    }
    public static byte[] encode(Proof.Context context,Snapshot snapshot,boolean compact){
        if(context.revision()!=REVISION||context.request()<=0)throw new IllegalArgumentException("recovery context");
        byte[] structured=FullChunkPacking.encode(snapshot,compact);
        if(structured!=null&&structured.length<snapshot.size())return frame(context,compact?COMPACT:STRUCTURED,structured);
        byte[] raw=snapshot.encode();
        byte[] packed=Compression.compress(raw,3);
        boolean compressed=packed.length<raw.length;
        return frame(context,compressed?1:0,compressed?packed:raw);
    }
    private static byte[] frame(Proof.Context context,int mode,byte[] payload){
        byte[] wire=new byte[NONCE+1+payload.length];
        System.arraycopy(context.challenge(),0,wire,0,NONCE);
        wire[NONCE]=(byte)mode;
        System.arraycopy(payload,0,wire,NONCE+1,payload.length);
        return wire;
    }
    private static void check(byte[] wire,boolean compact)throws IOException{
        if(wire.length<=NONCE+1||wire.length>Snapshot.MAX_BYTES+NONCE+1||(wire[NONCE]!=0&&wire[NONCE]!=1&&wire[NONCE]!=STRUCTURED&&!(compact&&wire[NONCE]==COMPACT)))
            throw new IOException("invalid recovery length or encoding");
    }
    public static Proof.Context context(Protocol.Config config,long id,Proof.Context previous,byte[] wire)throws IOException{
        return context(config,id,previous,wire,false);
    }
    public static Proof.Context context(Protocol.Config config,long id,Proof.Context previous,byte[] wire,boolean compact)throws IOException{
        check(wire,compact);
        if(id<=0||id!=previous.request()||(previous.revision()!=0&&previous.revision()!=1))throw new IOException("invalid recovery state");
        return Protocol.offer(config,id,previous.dimension(),previous.x(),previous.z(),REVISION,Arrays.copyOf(wire,NONCE));
    }
    public static Snapshot decode(byte[] wire)throws IOException{
        return decode(wire,false);
    }
    public static Snapshot decode(byte[] wire,boolean compact)throws IOException{
        check(wire,compact);
        byte[] raw=wire[NONCE]!=0?Compression.decompress(wire,NONCE+1,wire.length-NONCE-1,Snapshot.MAX_BYTES,null)
            :Arrays.copyOfRange(wire,NONCE+1,wire.length);
        return switch(wire[NONCE]){
            case STRUCTURED,COMPACT -> FullChunkPacking.decode(raw,wire[NONCE]==COMPACT);
            default -> Snapshot.decode(raw);
        };
    }
}
