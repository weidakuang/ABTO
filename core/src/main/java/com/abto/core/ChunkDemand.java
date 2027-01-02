package com.abto.core;

import java.io.*;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Bounded, authenticated ordering hints. The server independently checks tracking permissions. */
public record ChunkDemand(long sequence,String dimension,List<Long> positions,Set<Long> cached) {
    public ChunkDemand(long sequence,String dimension,List<Long> positions){this(sequence,dimension,positions,Set.of());}
    public static final int MAX_POSITIONS=256,MAX_BYTES=8+4+256+4+8*MAX_POSITIONS+32+MAX_POSITIONS/8;
    public ChunkDemand {
        positions=List.copyOf(positions);cached=Set.copyOf(cached);
        if(!cached.isEmpty()&&!new HashSet<>(positions).containsAll(cached))throw new IllegalArgumentException("cache hint outside demand");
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
    /**
     * The validated demand has unique positions in wire order. Stable partitioning
     * by server urgency preserves the rank of each eligible position. Retain at
     * most one window per group, even for a completely new view.
     */
    public static <T> List<T> admission(SequencedSet<Long> demand, Map<Long,T> tracked,
            java.util.function.Predicate<T> waiting, java.util.function.Predicate<T> urgent,
            int capacity, int ordinarySlots) {
        if (capacity <= 0) return List.of();
        int count = Math.min(capacity, demand.size());
        int ordinaryLimit = Math.clamp(ordinarySlots, 0, count);
        var result = new ArrayList<T>(count);
        var ordinary = new ArrayList<T>(ordinaryLimit);
        for (Long pos : demand) {
            T task = tracked.get(pos);
            if (task == null || !waiting.test(task)) continue;
            if (urgent.test(task)) {
                result.add(task);
                if (result.size() == count) return result;
            } else if (result.size() + ordinary.size() < ordinaryLimit) {
                ordinary.add(task);
            }
        }
        for (int i = 0; i < ordinary.size() && result.size() < ordinaryLimit; i++)
            result.add(ordinary.get(i));
        return result;
    }

    public static int[] stationaryOrder(int radius) {
        if(radius<2||radius>32)throw new IllegalArgumentException("view");
        int half=radius+1,width=half*2+1;
        var values=new long[width*width];
        int count=0;
        for(int x=-half;x<=half;x++)for(int z=-half;z<=half;z++){
            int ring=Math.max(Math.abs(x),Math.abs(z));
            values[count++]=((long)ring<<32)|((long)(x*x+z*z)<<16)|((x+half)<<8)|(z+half);
        }
        Arrays.sort(values);
        var order=new int[count];
        for(int i=0;i<count;i++)order[i]=(int)values[i]&65535;
        return order;
    }
    private static final class Stationary {
        static final int[] ORDER=stationaryOrder(32);
        static final short[] RANK=new short[67*67];
        static {
            for(int i=0;i<ORDER.length;i++)RANK[(ORDER[i]>>>8)*67+(ORDER[i]&255)]=(short)i;
        }
    }
    public byte[] encodeAround(Protocol.Config config,int centerX,int centerZ){
        int count=positions.size();
        if(count<4)return encode(config);
        byte[] runs=new byte[3*count];
        int at=0,last=-2;
        for(long position:positions) {
            long x=dx(position,centerX)+33,z=dz(position,centerZ)+33;
            if(x<0||x>=67||z<0||z>=67)return encode(config);
            int rank=Stationary.RANK[(int)(x*67+z)];
            if(rank<=last)return encode(config);
            if(rank==last+1)runs[at-1]++;
            else {
                if(at+3>=2*(count-1))return encode(config);
                runs[at++]=(byte)(rank>>>8);runs[at++]=(byte)rank;runs[at++]=0;
            }
            last=rank;
        }
        int length=at;
        byte[] encoded=Binary.write(out->{
            out.writeLong(cached.isEmpty()?sequence:-sequence);Binary.string(out,dimension);
            out.writeInt(-MAX_POSITIONS-count);out.writeInt(centerX);out.writeInt(centerZ);out.write(runs,0,length);
        });
        return signed(config,encoded);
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
        out.writeLong(cached.isEmpty()?sequence:-sequence);Binary.string(out,dimension);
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
    public byte[] encode(Protocol.Config config){return signed(config,payload());}
    private byte[] signed(Protocol.Config config,byte[] payload){
        if(!cached.isEmpty()){
            int offset=payload.length;
            payload=Arrays.copyOf(payload,offset+(positions.size()+7)/8);
            for(int j=0;j<positions.size();j++)if(cached.contains(positions.get(j)))payload[offset+j/8]|=(byte)(1<<(j%8));
        }
        byte[] message=payload;
        return Binary.write(out->{out.write(message);out.write(mac(config,message));});
    }
    public static ChunkDemand decode(Protocol.Config config,byte[] bytes)throws IOException {
        if(bytes.length<48||bytes.length>MAX_BYTES)throw new IOException("chunk demand size");
        var payload=Arrays.copyOf(bytes,bytes.length-32);
        if(!MessageDigest.isEqual(mac(config,payload),Arrays.copyOfRange(bytes,bytes.length-32,bytes.length)))throw new IOException("chunk demand HMAC");
        var in=Binary.input(payload);long sequence=in.readLong();String dimension=Binary.string(in,256);
        int tag=in.readInt();
        if(tag < -2*MAX_POSITIONS || tag > MAX_POSITIONS || tag == -1 || tag == -MAX_POSITIONS-1)throw new IOException("invalid demand count");
        boolean runs=tag < -MAX_POSITIONS;
        int count=runs?-tag-MAX_POSITIONS:Math.abs(tag);
        var positions=new ArrayList<Long>(count);
        if(runs) {
            int cx=in.readInt(),cz=in.readInt(),next=0;
            while(positions.size()<count){
                int from=in.readUnsignedShort(),length=in.readUnsignedByte()+1;
                if(from<next||length>count-positions.size()||from+length>Stationary.ORDER.length)throw new IOException("demand runs");
                next=from+length;
                for(int j=from;j<next;j++){
                    int code=Stationary.ORDER[j];
                    long x=(long)cx+(code>>>8)-33,z=(long)cz+(code&255)-33;
                    if(x!=(int)x||z!=(int)z)throw new IOException("demand coordinate overflow");
                    positions.add((x&0xffffffffL)|(z<<32));
                }
            }
        }else if(tag<0){
            long anchor=in.readLong();positions.add(anchor);
            for(int j=1;j<count;j++){
                long x=(long)(int)anchor+in.readByte(),z=(long)(int)(anchor>>32)+in.readByte();
                if((int)x!=x||(int)z!=z)throw new IOException("demand coordinate overflow");
                positions.add((x&0xffffffffL)|(z<<32));
            }
        }else for(int i=0;i<count;i++)positions.add(in.readLong());
        Set<Long> hints=Set.of();
        if(sequence<0){
            sequence=-sequence;
            byte[] flags=new byte[(count+7)/8];in.readFully(flags);
            var bits=BitSet.valueOf(flags);
            if(bits.isEmpty()||bits.length()>count)throw new IOException("invalid cache mask");
            hints=new HashSet<>();
            for(int k=bits.nextSetBit(0);k>=0;k=bits.nextSetBit(k+1))hints.add(positions.get(k));
        }
        Binary.end(in);
        try{return new ChunkDemand(sequence,dimension,positions,hints);}catch(IllegalArgumentException e){throw new IOException("invalid demand",e);}
    }
}
