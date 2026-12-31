package com.abto.core;

import java.io.*;
import java.util.*;

/** Authenticated description of a candidate still held by the client; contains hashes, never terrain. */
public final class Baseline {
    public static final int MAX_BYTES=36+Snapshot.MAX_PARTS*36;
    private final byte[] digest;
    private final NavigableMap<Integer,byte[]> parts;
    private Baseline(byte[] digest,NavigableMap<Integer,byte[]> parts){this.digest=digest.clone();this.parts=parts;}
    public static Baseline of(Snapshot snapshot) {
        var hashes=new TreeMap<Integer,byte[]>();
        for(int key:snapshot.keys())hashes.put(key,snapshot.partDigest(key));
        return new Baseline(snapshot.digest(),hashes);
    }
    public byte[] digest(){return digest.clone();}
    public Set<Integer> keys(){return Collections.unmodifiableSet(parts.navigableKeySet());}
    public boolean matches(int key,byte[] bytes){return bytes!=null&&java.security.MessageDigest.isEqual(parts.getOrDefault(key,new byte[0]),Snapshot.sha256(bytes));}
    public byte[] encode(){return Binary.write(o->{o.write(digest);o.writeInt(parts.size());for(var e:parts.entrySet()){o.writeInt(e.getKey());o.write(e.getValue());}});}
    public static byte[] commitment(byte[] encoding){return Snapshot.sha256(Binary.write(o->{Binary.string(o,"ABTO/baseline-manifest/1");o.write(encoding);}));}
    public static Baseline decode(byte[] bytes)throws IOException {
        if(bytes.length>MAX_BYTES)throw new IOException("baseline limit");
        var in=Binary.input(bytes);var digest=new byte[32];in.readFully(digest);
        int count=Binary.count(in,Snapshot.MAX_PARTS),previous=-1;
        if(count==0)throw new IOException("empty baseline");
        var hashes=new TreeMap<Integer,byte[]>();
        for(int n=0;n<count;n++){int key=in.readInt();if(key<=previous)throw new IOException("baseline order");previous=key;var hash=new byte[32];in.readFully(hash);hashes.put(key,hash);}
        Binary.end(in);return new Baseline(digest,hashes);
    }
}
