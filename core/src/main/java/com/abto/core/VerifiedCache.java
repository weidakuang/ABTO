package com.abto.core;

import java.util.*;

public final class VerifiedCache {
    private record Key(String dimension,long position){}
    private record Stored(Snapshot raw, byte[] encoded, byte[] digest) {
        static Stored store(Snapshot snapshot) {
            if (snapshot.size() >= 16384) {
                byte[] data = LocalPacking.pack(snapshot);
                if (data.length + 32 < snapshot.size()) return new Stored(null,data,snapshot.digest());
            }
            return new Stored(snapshot,null,null);
        }
        int size() { return raw == null ? encoded.length + digest.length : raw.size(); }
        Snapshot restore() {
            if (raw != null) return raw;
            try {
                var result = Snapshot.decode(LocalPacking.unpack(encoded));
                return result.hasDigest(digest) ? result : null;
            } catch (java.io.IOException corrupt) {
                return null;
            }
        }
    }
    private final LinkedHashMap<Key,Stored> values=new LinkedHashMap<>(64,0.75f,true);
    private final int entries;
    private final long limit;
    private long bytes;
    private String scope;
    public VerifiedCache(int entries,long limit){
        if(entries<0||limit<0)throw new IllegalArgumentException("cache limits");
        this.entries=entries;this.limit=limit;
    }
    private static String identity(String server,Protocol.Config config) {
        return server+"\n"+config.player()+"\n"+config.world()+"\n"+HexFormat.of().formatHex(config.fingerprint());
    }
    public synchronized boolean hasHint(String server,Protocol.Config config,Proof.Context context){
        return identity(server,config).equals(scope) && values.containsKey(key(context));
    }
    public synchronized void bind(String server,Protocol.Config config){
        String next=identity(server,config);
        if(!next.equals(scope)){values.clear();bytes=0;scope=next;}
    }
    public synchronized void clear(){values.clear();bytes=0;scope=null;}
    public synchronized void bindAuthority(Protocol.Config config){
        String next=config.world()+"\n"+HexFormat.of().formatHex(config.fingerprint());
        if(!next.equals(scope)){clear();scope=next;}
    }
    public synchronized Snapshot lookup(Proof.Context context,byte[] digest){
        var snapshot=values.get(key(context));
        if(snapshot==null)return null;
        var value=snapshot.restore();
        return value!=null&&value.hasDigest(digest)?value:null;
    }
    public synchronized Set<Long> hints(String dimension,List<Long> positions){
        if(values.isEmpty())return Set.of();
        var result=new HashSet<Long>();
        for(long p:positions)if(values.containsKey(new Key(dimension,p)))result.add(p);
        return result;
    }
    private static Key key(Proof.Context context){
        return new Key(context.dimension(),(context.x()&0xffffffffL)|((long)context.z()<<32));
    }
    public synchronized Snapshot restore(Proof.Context context) {
        var value=values.get(key(context));
        if(value==null)return null;
        var result=value.restore();
        if(result==null)remove(context);
        return result;
    }
    private Stored remove(Proof.Context context) {
        var value=values.remove(key(context));
        if(value!=null)bytes-=value.size();
        return value;
    }
    public synchronized Snapshot take(Proof.Context context){
        Stored value=remove(context);
        return value==null?null:value.restore();
    }
    public synchronized void remember(Proof.Context context,Snapshot snapshot){
        if(scope==null||entries==0||limit==0)return;
        Stored prior=values.get(key(context));
        if(prior!=null && (prior.raw()!=null ? prior.raw()==snapshot : snapshot.hasDigest(prior.digest())))return;
        remove(context);
        Stored stored=Stored.store(snapshot);
        if(stored.size()>limit)return;
        values.put(key(context),stored);bytes+=stored.size();
        while(bytes>limit||values.size()>entries)bytes-=values.pollFirstEntry().getValue().size();
    }
    public synchronized long bytes(){return bytes;}
}
