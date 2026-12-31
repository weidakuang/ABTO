package com.abto.core;

import java.io.*;
import java.util.*;

/** A patch binds the client's live baseline commitment to the server's authoritative target. */
public final class Delta {
    private final byte[] baseDigest, targetDigest;
    private final NavigableMap<Integer, byte[]> replacements;
    private final SortedSet<Integer> removals;
    private Delta(byte[] base, byte[] target, NavigableMap<Integer, byte[]> changes, SortedSet<Integer> removed) {
        baseDigest = base.clone(); targetDigest = target.clone(); replacements = changes; removals = removed;
    }
    public static Delta between(Snapshot base, Snapshot target) {
        var changes = new TreeMap<Integer, byte[]>();
        var removed = new TreeSet<Integer>(base.keys()); removed.removeAll(target.keys());
        for (int key : target.keys()) if (!base.samePart(target,key)) changes.put(key, target.part(key));
        return new Delta(base.digest(), target.digest(), changes, removed);
    }
    public static Delta fromBaseline(Baseline base,Snapshot target) {
        var changes=new TreeMap<Integer,byte[]>();
        var removed=new TreeSet<>(base.keys());removed.removeAll(target.keys());
        for(int key:target.keys())if(!base.matches(key,target.part(key)))changes.put(key,target.part(key));
        return new Delta(base.digest(),target.digest(),changes,removed);
    }
    public Snapshot apply(Snapshot base) throws IOException {
        if (!base.hasDigest(baseDigest)) throw new IOException("wrong baseline");
        Snapshot result;
        try { result = base.withChanges(replacements,removals); } catch (IllegalArgumentException e) { throw new IOException(e); }
        if (!result.hasDigest(targetDigest)) throw new IOException("wrong patch target");
        return result;
    }
    public byte[] encode() {
        return Binary.write(out -> {
            out.write(baseDigest); out.write(targetDigest);
            out.writeInt(removals.size()); for (int key : removals) out.writeInt(key);
            out.writeInt(replacements.size());
            for (var e : replacements.entrySet()) { out.writeInt(e.getKey()); Binary.bytes(out, e.getValue()); }
        });
    }
    public static Delta decode(byte[] bytes) throws IOException {
        if (bytes.length > Snapshot.MAX_BYTES + 4096) throw new IOException("patch too large");
        var in = Binary.input(bytes);
        byte[] base = new byte[32], target = new byte[32]; in.readFully(base); in.readFully(target);
        var removed = new TreeSet<Integer>(); int previous = -1;
        int n = Binary.count(in, Snapshot.MAX_PARTS);
        for (int i = 0; i < n; i++) {
            int key = in.readInt(); if (key <= previous) throw new IOException("patch removal order");
            removed.add(key); previous = key;
        }
        var changed = new TreeMap<Integer, byte[]>(); previous = -1;
        n = Binary.count(in, Snapshot.MAX_PARTS);
        for (int i = 0; i < n; i++) {
            int key = in.readInt();
            if (key <= previous || removed.contains(key)) throw new IOException("patch replacement order");
            changed.put(key, Binary.bytes(in, Snapshot.MAX_BYTES)); previous = key;
        }
        Binary.end(in); return new Delta(base, target, changed, removed);
    }
}
