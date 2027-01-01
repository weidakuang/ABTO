package com.abto.core;

import java.io.*;
import java.nio.ByteBuffer;
import java.security.*;
import java.util.*;

/** Immutable, canonical, bounded collection of chunk components. No world mutation or I/O. */
public final class Snapshot {
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    public static final int MAX_PARTS = 256;
    private static final int MAGIC = 0x41425431;
    private final NavigableMap<Integer, byte[]> parts;
    private final int encodedSize;
    private final byte[] digest;

    public Snapshot(Map<Integer, byte[]> input) {
        this(copyParts(input));
    }

    /** Owns exactly the encoded bytes. No producer can retain a writable view. */
    public static final class Part {
        private final byte[] data;
        private Part(byte[] owned) { data=owned; }
        public static Part copyOf(byte[] input) {
            if(input.length>MAX_BYTES)throw new IllegalArgumentException("part too large");
            return new Part(input.clone());
        }
        public static Part encode(int[] values,byte[][] labels) {
            long size=(long)values.length*Integer.BYTES;
            for(var label:labels)size+=Integer.BYTES+(long)label.length;
            if(size>MAX_BYTES)throw new IllegalArgumentException("part too large");
            var buffer=ByteBuffer.allocate((int)size);
            buffer.asIntBuffer().put(values);
            buffer.position(values.length*Integer.BYTES);
            for(var label:labels)buffer.putInt(label.length).put(label);
            return new Part(buffer.array());
        }
        static Part restored(int[] values,byte[] suffix) {
            int bytes=values.length*Integer.BYTES;
            var buffer=ByteBuffer.allocate(bytes+suffix.length);
            buffer.asIntBuffer().put(values);
            buffer.position(bytes).put(suffix);
            return new Part(buffer.array());
        }
        public byte[] copy() { return data.clone(); }
    }

    public static Snapshot fromParts(Map<Integer,Part> input) {
        var owned=new TreeMap<Integer,byte[]>();
        for(var e:input.entrySet())owned.put(e.getKey(),e.getValue().data);
        return new Snapshot(owned);
    }

    /** This map and its arrays are already owned by immutable snapshots. */
    private Snapshot(NavigableMap<Integer, byte[]> owned) {
        encodedSize = validatedSize(owned);
        parts = Collections.unmodifiableNavigableMap(owned);
        // Same canonical byte sequence, without building and retaining a second
        // chunk-sized array solely to compute its digest.
        var hash = newDigest();
        var header = ByteBuffer.allocate(8);
        header.putInt(MAGIC).putInt(parts.size()); hash.update(header.array());
        for (var e : parts.entrySet()) {
            header.clear(); header.putInt(e.getKey()).putInt(e.getValue().length);
            hash.update(header.array()); hash.update(e.getValue());
        }
        digest = hash.digest();
    }

    private static int validatedSize(Map<Integer, byte[]> input) {
        if (input.isEmpty() || input.size() > MAX_PARTS) throw new IllegalArgumentException("snapshot part count");
        long length = 8;
        for (var e : input.entrySet()) {
            if (e.getKey() == null || e.getKey() < 0 || e.getValue() == null) throw new IllegalArgumentException("snapshot part");
            length += 8L + e.getValue().length;
            if (length > MAX_BYTES) throw new IllegalArgumentException("snapshot too large");
        }
        return (int)length;
    }

    private static NavigableMap<Integer, byte[]> copyParts(Map<Integer, byte[]> input) {
        validatedSize(input);
        var copy = new TreeMap<Integer, byte[]>();
        input.forEach((key,value)->copy.put(key,value.clone()));
        return copy;
    }

    /** Replacement arrays are copied; unchanged immutable parts are shared only
     * internally. No writable internal array escapes through the public API.
     */
    public Snapshot withChanges(Map<Integer, byte[]> replacements, Set<Integer> removals) {
        var next = new TreeMap<>(parts);
        for (int key : removals) next.remove(key);
        next.putAll(replacements);
        validatedSize(next);
        replacements.forEach((key,value)->next.put(key,value.clone()));
        return new Snapshot(next);
    }

    public static Snapshot decode(byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw new IOException("snapshot too large");
        var in = Binary.input(bytes);
        if (in.readInt() != MAGIC) throw new IOException("snapshot format");
        int count = Binary.count(in, MAX_PARTS);
        var parts = new TreeMap<Integer, byte[]>();
        int previous = -1;
        for (int i = 0; i < count; i++) {
            int key = in.readInt();
            if (key <= previous) throw new IOException("noncanonical part order");
            previous = key;
            parts.put(key, Binary.bytes(in, MAX_BYTES));
        }
        Binary.end(in);
        try { return new Snapshot(parts); } catch (IllegalArgumentException e) { throw new IOException(e); }
    }

    public Set<Integer> keys() { return parts.navigableKeySet(); }
    ByteBuffer view(int key) {
        var bytes=parts.get(key);
        return bytes==null?null:ByteBuffer.wrap(bytes).asReadOnlyBuffer();
    }
    public byte[] part(int key) { var b = parts.get(key); return b == null ? null : b.clone(); }
    public byte[] encode() {
        byte[] result=new byte[encodedSize];
        encodeInto(result);
        return result;
    }
    void encodeInto(byte[] bytes) {
        var output=ByteBuffer.wrap(bytes);
        output.putInt(MAGIC).putInt(parts.size());
        for(var e:parts.entrySet())output.putInt(e.getKey()).putInt(e.getValue().length).put(e.getValue());
    }
    public byte[] digest() { return digest.clone(); }
    public int size() { return encodedSize; }
    public boolean samePart(Snapshot other,int key) { return Arrays.equals(parts.get(key),other.parts.get(key)); }
    public byte[] partDigest(int key) { var b=parts.get(key);return b==null?null:sha256(b); }
    public boolean sameContent(Snapshot other) {
        return parts.keySet().equals(other.parts.keySet())&&parts.keySet().stream().allMatch(key->samePart(other,key));
    }
    public boolean hasDigest(byte[] expected) { return MessageDigest.isEqual(digest, expected); }
    public static byte[] sha256(byte[] input) {
        return newDigest().digest(input);
    }
    private static MessageDigest newDigest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
}
