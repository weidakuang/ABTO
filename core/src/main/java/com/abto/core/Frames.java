package com.abto.core;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.function.Consumer;

/** Length-framed messages inside TLS. Lengths are checked before allocating. */
public final class Frames {
    public static final int MAX_FRAME = Snapshot.MAX_BYTES + 8192;
    public static final int HELLO = 1, CONFIG = 2, OFFER = 3, PROOF = 4, ACCEPT = 5,
            DELTA = 6, READY = 7, DECLINE = 8, CANCEL = 9, BASELINE_REQUEST=10, BASELINE=11,
            CLIENT_EVENT=12, RELEASE=13, PREVIEW=14, INITIAL_UPDATES=15, DEMAND=16, GENERATION_RELEASE=17, AUTHORIZE=18,
            RECOVER=19, REQUEST_FULL=20, CACHE_PROOF=21, REGENERATE=22, EXPECTED_PROOF=23, PROOF_DETAIL=24;
    public record Message(int type, long request, byte[] body) {
        public Message {
            if (type < HELLO || type > PROOF_DETAIL || request < 0 || body.length > MAX_FRAME - 9) throw new IllegalArgumentException("frame");
            body = body.clone();
        }
        public void erase(){java.util.Arrays.fill(body,(byte)0);}
        @Override public byte[] body() { return body.clone(); }
        private boolean compact(){return request<=65535 && body.length<1024;}
        int wireSize(){return (compact()?4:13)+body.length;}
        void put(ByteBuffer wire) {
            if(compact())wire.putInt(Integer.MIN_VALUE | (type<<26) | (body.length<<16) | (int)request);
            else wire.putInt(body.length+9).put((byte)type).putLong(request);
            wire.put(body);
        }
        public byte[] encode() {
            var wire=ByteBuffer.allocate(wireSize());put(wire);return wire.array();
        }
    }
    private final ByteBuffer header = ByteBuffer.allocate(4);
    private ByteBuffer body;
    private final Consumer<Message> consumer;
    private final int limit;
    public Frames(Consumer<Message> consumer) { this(consumer,MAX_FRAME); }
    public Frames(Consumer<Message> consumer,int limit) {this.consumer=consumer;if(limit<9||limit>MAX_FRAME)throw new IllegalArgumentException("frame limit");this.limit=limit;}
    public void accept(ByteBuffer input) throws IOException {
        while (input.hasRemaining()) {
            if (body == null) {
                copy(input, header);
                if (header.hasRemaining()) return;
                header.flip(); int n = header.getInt(); header.clear();
                if (n < 0) {
                    int type = (n >>> 26) & 31, length = (n >>> 16) & 1023;
                    if (type < HELLO || type > PROOF_DETAIL || length + 9 > limit) throw new IOException("short frame limit/type");
                    body = ByteBuffer.allocate(length + 9).put((byte)type).putLong(n & 65535);
                } else {
                    if (n < 9 || n > limit) throw new IOException("frame limit");
                    body = ByteBuffer.allocate(n);
                }
            }
            copy(input, body);
            if (!body.hasRemaining()) {
                body.flip(); int type = body.get() & 255; long id = body.getLong();
                byte[] payload = new byte[body.remaining()]; body.get(payload); if(type==CONFIG)java.util.Arrays.fill(body.array(),(byte)0); body = null;
                try { consumer.accept(new Message(type, id, payload)); }
                catch (IllegalArgumentException e) { throw new IOException("invalid message", e); }
                finally { if(type==CONFIG)java.util.Arrays.fill(payload,(byte)0); }
            }
        }
    }
    private static void copy(ByteBuffer from, ByteBuffer to) {
        int n = Math.min(from.remaining(), to.remaining());
        int end = from.limit(); from.limit(from.position() + n); to.put(from); from.limit(end);
    }
    public boolean partial() { return header.position() != 0 || body != null; }
    public void clear() { header.clear(); if (body != null) java.util.Arrays.fill(body.array(), (byte)0); body = null; }
}
