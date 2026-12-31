package com.abto.core;

import java.io.*;
import java.util.zip.*;

public final class Compression {
    private Compression() {}
    private static final java.util.concurrent.ArrayBlockingQueue<Deflater> encoders=new java.util.concurrent.ArrayBlockingQueue<>(4);
    private static final java.util.concurrent.ArrayBlockingQueue<Inflater> decoders=new java.util.concurrent.ArrayBlockingQueue<>(4);
    static byte[] compressSuffix(byte[] bytes,int offset,int prefix,int level){
        Deflater deflater=encoders.poll();
        if(deflater==null)deflater=new Deflater(level);
        try {
            deflater.setLevel(level);
            deflater.setInput(bytes,offset+prefix,bytes.length-offset-prefix);
            deflater.finish();
            var out=new ByteArrayOutputStream(Math.min(4096,bytes.length));
            out.write(bytes,offset,prefix);
            byte[] buffer=new byte[4096];
            while(!deflater.finished())out.write(buffer,0,deflater.deflate(buffer));
            return out.toByteArray();
        }finally{
            deflater.reset();
            if(!encoders.offer(deflater))deflater.end();
        }
    }
    public static byte[] compress(byte[] bytes) {
        return compress(bytes,3);
    }
    public static byte[] compress(byte[] bytes,int level) {
        return compress(bytes,0,bytes.length,level);
    }
    static byte[] compress(byte[] bytes,int offset,int length,int level){
        var deflater = new Deflater(level);
        try {
            deflater.setInput(bytes,offset,length); deflater.finish();
            var out = new ByteArrayOutputStream(); var buffer = new byte[8192];
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer));
            return out.toByteArray();
        } finally { deflater.end(); }
    }
    public static byte[] decompress(byte[] bytes, int limit) throws IOException {
        return decompress(bytes,0,bytes.length,limit,null);
    }
    static byte[] decompress(byte[] bytes,int offset,int length,int limit,byte[] prefix) throws IOException {
        Inflater inflater=prefix==null?null:decoders.poll();
        if(inflater==null)inflater=new Inflater();
        try {
            inflater.setInput(bytes,offset,length); var out = new ByteArrayOutputStream(); var buffer = new byte[8192];
            if(prefix!=null)out.write(prefix);
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                if (out.size() + (long)n > limit) throw new IOException("decompression limit");
                if (n == 0 && !inflater.finished()) throw new IOException("incomplete/unsupported compressed stream");
                out.write(buffer, 0, n);
            }
            if (inflater.getRemaining() != 0) throw new IOException("trailing compressed data");
            return out.toByteArray();
        } catch (DataFormatException e) { throw new IOException("invalid compression", e); }
        finally {
            inflater.reset();
            if(prefix==null||!decoders.offer(inflater))inflater.end();
        }
    }
    public enum Kind { FULL, DELTA }
    public record Choice(Kind kind, byte[] compressed) {
        public Choice { compressed = compressed.clone(); }
        @Override public byte[] compressed() { return compressed.clone(); }
    }
    /** Full bytes must be the actual vanilla wire encoding; include framing costs in both candidates. */
    public static Choice choose(Snapshot baseline, Snapshot target, byte[] vanillaFull, int fullOverhead, int deltaOverhead) {
        byte[] full = compress(vanillaFull);
        if (baseline != null) {
            byte[] delta = compress(Delta.between(baseline, target).encode());
            if ((long)delta.length + deltaOverhead < (long)full.length + fullOverhead) return new Choice(Kind.DELTA, delta);
        }
        return new Choice(Kind.FULL, full);
    }
    /** Actual native packet including its id, vanilla zlib level/threshold, conservative TLS framing allowance. */
    public static Choice chooseForVanilla(Snapshot baseline,Snapshot target,byte[] vanillaPacket,int threshold,int deltaEnvelope) {
        return choosePatchForVanilla(baseline==null?null:Delta.between(baseline,target),vanillaPacket,threshold,deltaEnvelope);
    }
    public static Choice choosePatchForVanilla(Delta delta,byte[] vanillaPacket,int threshold,int deltaEnvelope) {
        byte[] full=threshold>=0&&vanillaPacket.length>=threshold?compress(vanillaPacket,Deflater.DEFAULT_COMPRESSION):vanillaPacket;
        if(delta!=null){byte[] patch=compress(delta.encode());
            long framing=deltaEnvelope+256L+128L*(1+patch.length/16384);
            if(patch.length+framing<full.length)return new Choice(Kind.DELTA,patch);
        }
        return new Choice(Kind.FULL,full);
    }
}
