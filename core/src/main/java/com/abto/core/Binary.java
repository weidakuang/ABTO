package com.abto.core;

import java.io.*;
import java.nio.charset.StandardCharsets;

public final class Binary {
    private Binary() {}
    @FunctionalInterface public interface Writer { void write(DataOutputStream out) throws IOException; }
    public static byte[] write(Writer writer) {
        try { var b = new ByteArrayOutputStream(); try (var out = new DataOutputStream(b)) { writer.write(out); } return b.toByteArray(); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }
    public static DataInputStream input(byte[] data) { return new DataInputStream(new ByteArrayInputStream(data)); }
    public static int count(DataInputStream in, int max) throws IOException {
        int n = in.readInt(); if (n < 0 || n > max) throw new IOException("invalid length: " + n); return n;
    }
    public static void bytes(DataOutputStream out, byte[] bytes) throws IOException { out.writeInt(bytes.length); out.write(bytes); }
    public static byte[] bytes(DataInputStream in, int max) throws IOException {
        int n = count(in, max);
        if (n > in.available()) throw new EOFException("truncated field");
        return in.readNBytes(n);
    }
    public static void string(DataOutputStream out, String value) throws IOException { bytes(out, value.getBytes(StandardCharsets.UTF_8)); }
    public static String string(DataInputStream in, int max) throws IOException {
        byte[] value = bytes(in, max);
        String decoded = new String(value, StandardCharsets.UTF_8);
        if (!java.util.Arrays.equals(value, decoded.getBytes(StandardCharsets.UTF_8))) throw new IOException("invalid UTF-8");
        return decoded;
    }
    public static void end(DataInputStream in) throws IOException { if (in.available() != 0) throw new IOException("trailing bytes"); }
}
