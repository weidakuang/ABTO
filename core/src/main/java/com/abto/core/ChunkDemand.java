package com.abto.core;

import java.io.*;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Bounded, authenticated ordering hints. The server independently checks tracking permissions. */
public record ChunkDemand(long sequence,String dimension,List<Long> positions) {
    public static final int MAX_POSITIONS=256,MAX_BYTES=8+4+256+4+8*MAX_POSITIONS+32;
    public ChunkDemand {
        positions=List.copyOf(positions);
        if(sequence<=0||dimension.isEmpty()||dimension.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>256||positions.size()>MAX_POSITIONS
            ||new HashSet<>(positions).size()!=positions.size())throw new IllegalArgumentException("chunk demand");
    }
    private static long dx(long p,int x){return (long)(int)p-x;}
    private static long dz(long p,int z){return (long)(int)(p>>32)-z;}
    /** Nearest rings first; actual movement can only break ties within a ring. */
    public static Comparator<Long> priority(int x,int z,double motionX,double motionZ){
        boolean moving=Double.isFinite(motionX)&&Double.isFinite(motionZ)&&Math.abs(motionX)+Math.abs(motionZ)>=.01;
        return Comparator.<Long>comparingLong(p->Math.max(Math.abs(dx(p,x)),Math.abs(dz(p,z))))
            .thenComparingDouble(p->moving?-dx(p,x)*motionX-dz(p,z)*motionZ:0)
            .thenComparingDouble(p->(double)dx(p,x)*dx(p,x)+(double)dz(p,z)*dz(p,z))
            .thenComparingInt(p->(int)(long)p).thenComparingInt(p->(int)(p>>32));
    }
    private boolean relative() {
        if(positions.size()<2)return false;
        long anchor=positions.getFirst();
        for(long p:positions) {
            long x=dx(p,(int)anchor),z=dz(p,(int)(anchor>>32));
            if(x<Byte.MIN_VALUE||x>Byte.MAX_VALUE||z<Byte.MIN_VALUE||z>Byte.MAX_VALUE)return false;
        }
        return true;
    }
    private byte[] payload(){return Binary.write(out->{
        out.writeLong(sequence);Binary.string(out,dimension);
        boolean small=relative();
        out.writeInt(small?-positions.size():positions.size());
        if(!small){for(long p:positions)out.writeLong(p);return;}
        long anchor=positions.getFirst();out.writeLong(anchor);
        for(int i=1;i<positions.size();i++){
            long p=positions.get(i);
            out.writeByte((int)dx(p,(int)anchor));out.writeByte((int)dz(p,(int)(anchor>>32)));
        }
    });}
    private static byte[] mac(Protocol.Config config,byte[] payload) {
        try {
            var h=Mac.getInstance("HmacSHA256");h.init(new SecretKeySpec(config.key(),"HmacSHA256"));
            h.update(Binary.write(out->{Binary.string(out,"ABTO/13/chunk-demand");
                for(var id:List.of(config.session(),config.player(),config.world())){out.writeLong(id.getMostSignificantBits());out.writeLong(id.getLeastSignificantBits());}
                out.write(config.fingerprint());}));
            return h.doFinal(payload);
        }catch(GeneralSecurityException e){throw new IllegalStateException(e);}
    }
    public byte[] encode(Protocol.Config config){var payload=payload();return Binary.write(out->{out.write(payload);out.write(mac(config,payload));});}
    public static ChunkDemand decode(Protocol.Config config,byte[] bytes)throws IOException {
        if(bytes.length<48||bytes.length>MAX_BYTES)throw new IOException("chunk demand size");
        var payload=Arrays.copyOf(bytes,bytes.length-32);
        if(!MessageDigest.isEqual(mac(config,payload),Arrays.copyOfRange(bytes,bytes.length-32,bytes.length)))throw new IOException("chunk demand HMAC");
        var in=Binary.input(payload);long sequence=in.readLong();String dimension=Binary.string(in,256);
        int tag=in.readInt();
        if(tag < -MAX_POSITIONS || tag > MAX_POSITIONS || tag == -1)throw new IOException("invalid demand count");
        int count=Math.abs(tag);var positions=new ArrayList<Long>(count);
        if(tag<0){
            long anchor=in.readLong();positions.add(anchor);
            for(int j=1;j<count;j++){
                long x=(long)(int)anchor+in.readByte(),z=(long)(int)(anchor>>32)+in.readByte();
                if((int)x!=x||(int)z!=z)throw new IOException("demand coordinate overflow");
                positions.add((x&0xffffffffL)|(z<<32));
            }
        }else for(int i=0;i<count;i++)positions.add(in.readLong());
        Binary.end(in);
        try{return new ChunkDemand(sequence,dimension,positions);}catch(IllegalArgumentException e){throw new IOException("invalid demand",e);}
    }
}
