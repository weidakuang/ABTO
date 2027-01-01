package com.abto.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import net.jpountz.lz4.LZ4Factory;
import net.jpountz.lz4.LZ4Exception;

/** Local, bounded storage only. These blocks never come from a connection or save file. */
public final class LocalPacking {
    private static final LZ4Factory LZ4 = LZ4Factory.fastestJavaInstance();
    private static final int MAX_SCRATCH = 1024 * 1024;
    private static final ThreadLocal<byte[]> OUTPUT = ThreadLocal.withInitial(() -> new byte[0]);
    private static final ThreadLocal<byte[]> INPUT = ThreadLocal.withInitial(() -> new byte[0]);
    private LocalPacking() {}

    static byte[] pack(Snapshot snapshot) {
        int size=snapshot.size();
        if(size>MAX_SCRATCH)return pack(snapshot.encode());
        byte[] buffer=INPUT.get();
        if(buffer.length<size){
            buffer=new byte[Math.min(MAX_SCRATCH, Integer.highestOneBit(size - 1) << 1)];
            INPUT.set(buffer);
        }
        snapshot.encodeInto(buffer);
        return pack(buffer,size);
    }

    public static byte[] pack(byte[] data) {
        if (data.length == 0 || data.length > Snapshot.MAX_BYTES) throw new IllegalArgumentException("storage size");
        return pack(data,data.length);
    }
    private static byte[] pack(byte[] data,int length) {
        var compressor = LZ4.fastCompressor();
        int bound = 4 + compressor.maxCompressedLength(length);
        byte[] tmp = OUTPUT.get();
        if (tmp.length < bound) {
            tmp = new byte[bound];
            if (bound <= MAX_SCRATCH) OUTPUT.set(tmp);
        }
        ByteBuffer.wrap(tmp).putInt(length);
        int used = compressor.compress(data, 0, length, tmp, 4, bound - 4);
        return Arrays.copyOf(tmp, used + 4);
    }

    public static byte[] unpack(byte[] block) throws IOException {
        if (block.length < 5) throw new IOException("truncated local block");
        int length = ByteBuffer.wrap(block).getInt();
        if (length <= 0 || length > Snapshot.MAX_BYTES) throw new IOException("invalid local block size");
        byte[] data = new byte[length];
        try {
            int used = LZ4.safeDecompressor().decompress(block, 4, block.length-4, data, 0, length);
            if (used != length) throw new IOException("local block size mismatch");
        } catch (LZ4Exception invalid) {
            throw new IOException("invalid local block", invalid);
        }
        return data;
    }
}
