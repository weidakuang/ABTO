package com.abto.core;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.BitSet;

/** Small per-section palette of changed states, ordered by linear YZX index. */
public final class SectionPatch {
    private SectionPatch() {}
    private static final int MAX_STATES = 64;
    private static int linear(int packed) {
        return (packed & 15) << 8 | (packed & 240) | ((packed >>> 8) & 15);
    }
    private static void put(DataOutputStream out, int value) throws IOException {
        while (value >= 128) {
            out.writeByte(value | 128);
            value >>>= 7;
        }
        out.writeByte(value);
    }
    private static int get(DataInputStream in, int limit) throws IOException {
        int value = 0;
        for (int shift = 0; shift <= 28; shift += 7) {
            int b = in.readUnsignedByte();
            if (shift == 28 && b > 7) break;
            value |= (b & 127) << shift;
            if (b < 128) {
                if (value > limit || (shift > 0 && b == 0)) break;
                return value;
            }
        }
        throw new IOException("invalid delta integer");
    }

    /** Returns null when the ordinary section record is the better representation. */
    public static byte[] encode(int section, long[] changes, int count) {
        if (section < 0 || section > 127 || count < 1 || count > 4096 || count > changes.length)
            throw new IllegalArgumentException("section bounds");
        int[] states = new int[Math.min(count, MAX_STATES)];
        byte[] indexes = new byte[count];
        int size = 0, previous = -1, nativeBytes = 8 + (count < 128 ? 1 : 2);
        for (int i = 0; i < count; i++) {
            long entry = changes[i];
            int pos = linear((int)entry);
            if ((entry >>> 12) > Integer.MAX_VALUE || pos <= previous)
                throw new IllegalArgumentException("unordered section edit");
            previous = pos;
            int state = (int)(entry >>> 12);
            int id = 0;
            while (id < size && states[id] != state) id++;
            if (id == size) {
                if (size == MAX_STATES) return null;
                states[size++] = state;
            }
            indexes[i] = (byte)id;
            nativeBytes += Math.max(1, (70 - Long.numberOfLeadingZeros(entry)) / 7);
        }
        int paletteSize = size;
        byte[] encoded = Binary.write(out -> {
            out.writeByte(section);
            put(out, count);
            out.writeByte(paletteSize);
            for (int i = 0; i < paletteSize; i++) put(out, states[i]);
            int bits = 32 - Integer.numberOfLeadingZeros(paletteSize - 1);
            int cursor = 0;
            for (int i = 0; i < count; i++) {
                int next = linear((int)changes[i]);
                put(out, ((next - cursor) << bits) | indexes[i]);
                cursor = next + 1;
            }
        });
        return encoded.length < nativeBytes ? encoded : null;
    }

    /** Edits only a detached copy. The caller verifies the complete target before publishing. */
    public static int apply(byte[] data, int sections, int registrySize, Snapshot base,
                            BitSet seen, java.util.Map<Integer, byte[]> parts) throws IOException {
        var in = Binary.input(data);
        int section = in.readUnsignedByte();
        if (section >= sections || seen.get(section)) throw new IOException("duplicate or invalid section");
        int count = get(in, 4096), size = in.readUnsignedByte();
        if (count < 1 || size < 1 || size > MAX_STATES || size > count || registrySize < 1)
            throw new IOException("invalid section palette");
        int[] palette = new int[size];
        for (int i = 0; i < size; i++) {
            int state = get(in, registrySize - 1);
            for (int j = 0; j < i; j++) if (palette[j] == state) throw new IOException("duplicate state");
            palette[i] = state;
        }
        byte[] raw = base.part(section + 1);
        if (raw == null || raw.length < 4096 * 4) throw new IOException("invalid section data");
        int bits = 32 - Integer.numberOfLeadingZeros(size - 1);
        int mask = (1 << bits) - 1;
        var output = ByteBuffer.wrap(raw);
        int cursor = 0;
        for (int i = 0; i < count; i++) {
            int value = get(in, (4096 << bits) - 1);
            int id = value & mask;
            int index = cursor + (value >>> bits);
            if (id >= size || index >= 4096) throw new IOException("invalid section edit");
            output.putInt(index * 4, palette[id]);
            cursor = index + 1;
        }
        Binary.end(in);
        seen.set(section);
        parts.put(section + 1, raw);
        return section;
    }
}
