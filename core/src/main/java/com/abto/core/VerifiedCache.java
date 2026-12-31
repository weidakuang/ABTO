package com.abto.core;

import java.util.*;

public final class VerifiedCache {
    private record Key(String dimension,long position){}
    private final LinkedHashMap<Key,Snapshot> values=new LinkedHashMap<>(64,0.75f,true);
    private final int entries;
    private final long limit;
    private long bytes;
    private String scope;
    public VerifiedCache(int entries,long limit){
        if(entries<0||limit<0)throw new IllegalArgumentException("cache limits");
        this.entries=entries;this.limit=limit;
    }
    public synchronized void bind(String server,Protocol.Config config){
        String next=server+"\n"+config.player()+"\n"+config.world()+"\n"+HexFormat.of().formatHex(config.fingerprint());
        if(!next.equals(scope)){values.clear();bytes=0;scope=next;}
    }
    public synchronized void clear(){values.clear();bytes=0;scope=null;}
    public synchronized void bindAuthority(Protocol.Config config){
        String next=config.world()+"\n"+HexFormat.of().formatHex(config.fingerprint());
        if(!next.equals(scope)){clear();scope=next;}
    }
    public synchronized Snapshot lookup(Proof.Context context,byte[] digest){
        var snapshot=values.get(key(context));
        return snapshot!=null&&snapshot.hasDigest(digest)?snapshot:null;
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
    public synchronized Snapshot take(Proof.Context context){
        var snapshot=values.remove(key(context));
        if(snapshot!=null)bytes-=snapshot.size();
        return snapshot;
    }
    public synchronized void remember(Proof.Context context,Snapshot snapshot){
        if(scope==null||entries==0)return;
        take(context);
        if(snapshot.size()>limit)return;
        values.put(key(context),snapshot);bytes+=snapshot.size();
        while(bytes>limit||values.size()>entries)bytes-=values.pollFirstEntry().getValue().size();
    }
    public synchronized long bytes(){return bytes;}
}
