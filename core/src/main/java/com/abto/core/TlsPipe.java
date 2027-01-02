package com.abto.core;

import javax.net.ssl.*;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Ordered TLS 1.3 over reliable Forge payloads. This class never accesses a game world. */
public final class TlsPipe implements AutoCloseable {
    public static final int MAX_RECORD_FRAGMENT = 24 * 1024;
    private static final String BASE="abto/1", PACKED="abto/1-full4";
    private final boolean offerPacked;
    private volatile boolean packed;
    private final SSLEngine engine;
    private final Executor delegatedExecutor;
    private final Consumer<byte[]> sendRecord;
    private final Consumer<Throwable> failure;
    private final Runnable opened;
    private final Frames frames;
    private final ByteBuffer input = ByteBuffer.allocate(128 * 1024);
    private final ByteBuffer output = ByteBuffer.allocate(64 * 1024);
    private final ByteBuffer plaintext = ByteBuffer.allocate(64 * 1024);
    private final Deque<ByteBuffer> outgoing = new ArrayDeque<>();
    private int queuedBytes;
    private boolean started, ready, closed, delegated;

    public TlsPipe(SSLContext context, boolean client, Executor delegatedExecutor, Consumer<byte[]> sendRecord,
                   Consumer<Frames.Message> messages, Runnable opened, Consumer<Throwable> failure) {
        this(context,client,delegatedExecutor,sendRecord,messages,opened,failure,false);
    }
    public TlsPipe(SSLContext context, boolean client, Executor delegatedExecutor, Consumer<byte[]> sendRecord,
                   Consumer<Frames.Message> messages, Runnable opened, Consumer<Throwable> failure, boolean offerPacked) {
        this.offerPacked=offerPacked;
        engine = context.createSSLEngine(); engine.setUseClientMode(client);
        engine.setEnabledProtocols(new String[]{"TLSv1.3"});
        var parameters = engine.getSSLParameters();
        parameters.setApplicationProtocols(offerPacked?new String[]{PACKED,BASE}:new String[]{BASE});
        engine.setSSLParameters(parameters);
        this.delegatedExecutor = delegatedExecutor; this.sendRecord = sendRecord; this.opened = opened; this.failure = failure;
        // Uploads are proofs or a bounded manifest of SHA-256 hashes, never chunk contents.
        frames = new Frames(messages,client?Frames.MAX_FRAME:9+Baseline.MAX_BYTES+32);
    }
    public boolean compactRecovery(){return packed;}
    public synchronized void start() {
        if (started || closed) return;
        try { started = true; engine.beginHandshake(); pump(); } catch (Throwable error) { fail(error); }
    }
    public synchronized void receive(byte[] fragment) {
        if (closed) return;
        try {
            if (!started || fragment.length == 0 || fragment.length > MAX_RECORD_FRAGMENT || fragment.length > input.remaining()) throw new IOException("TLS fragment limit/state");
            input.put(fragment); pump();
        } catch (Throwable error) { fail(error); }
    }
    public synchronized void send(Frames.Message message) {
        if (closed) return;
        try {
            var buffer = reserve(message.wireSize());
            message.put(buffer);
            enqueue(buffer);
        } catch (Throwable error) { fail(error); }
    }
    public synchronized void sendBatch(List<Frames.Message> messages) {
        if (closed || messages.isEmpty()) return;
        try {
            if (messages.size() > Protocol.MAX_CANDIDATE_WINDOW) throw new IOException("batch size");
            int size = 0;
            for (var message : messages) size = Math.addExact(size, message.wireSize());
            var buffer = reserve(size);
            for (var message : messages) message.put(buffer);
            enqueue(buffer);
        } catch (Throwable error) { fail(error); }
    }
    private ByteBuffer reserve(int bytes) throws IOException {
        if ((long)queuedBytes + bytes > 2L * Frames.MAX_FRAME) throw new IOException("TLS outgoing limit");
        return ByteBuffer.allocate(bytes);
    }
    private void enqueue(ByteBuffer buffer) throws IOException {
        buffer.flip(); queuedBytes += buffer.remaining(); outgoing.add(buffer); pump();
    }
    private void pump() throws IOException {
        if (delegated || closed) return;
        for (int iterations = 0; iterations < 4096 && !closed; iterations++) {
            var status = engine.getHandshakeStatus();
            if (status == SSLEngineResult.HandshakeStatus.NEED_TASK) {
                var tasks = new ArrayList<Runnable>(); Runnable task;
                while ((task = engine.getDelegatedTask()) != null) tasks.add(task);
                // Application records share ordering with native Minecraft packets. Do not defer post-handshake processing.
                if(ready){tasks.forEach(Runnable::run);continue;}
                delegated = true;
                delegatedExecutor.execute(() -> {
                    try {
                        tasks.forEach(Runnable::run);
                        synchronized (this) { delegated = false; if (!closed) pump(); }
                    } catch (Throwable e) { synchronized (this) { fail(e); } }
                });
                return;
            }
            if (!ready && status == SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING) {
                String selected=engine.getApplicationProtocol();
                boolean compact=offerPacked&&PACKED.equals(selected);
                if (!"TLSv1.3".equals(engine.getSession().getProtocol()) || !(BASE.equals(selected)||compact))
                    throw new IOException("TLS negotiation mismatch");
                packed=compact;
                ready = true; opened.run();
            }
            boolean progress = false;
            if (input.position() > 0 && status != SSLEngineResult.HandshakeStatus.NEED_WRAP) {
                input.flip(); plaintext.clear();
                SSLEngineResult result;
                try { result = engine.unwrap(input, plaintext); } finally { input.compact(); }
                if (result.getStatus() == SSLEngineResult.Status.CLOSED) throw new IOException("TLS peer closed");
                if (result.getStatus() == SSLEngineResult.Status.BUFFER_OVERFLOW) throw new IOException("TLS plaintext overflow");
                if (plaintext.position() > 0) { plaintext.flip(); frames.accept(plaintext); }
                progress = result.bytesConsumed() > 0 || result.bytesProduced() > 0;
                if (progress || engine.getHandshakeStatus() != status) continue;
            }
            status = engine.getHandshakeStatus();
            if (status == SSLEngineResult.HandshakeStatus.NEED_WRAP || (ready && !outgoing.isEmpty())) {
                ByteBuffer source = ready && !outgoing.isEmpty() ? outgoing.peek() : ByteBuffer.allocate(0);
                output.clear(); var result = engine.wrap(source, output);
                queuedBytes -= result.bytesConsumed();
                if (!outgoing.isEmpty() && !outgoing.peek().hasRemaining()) outgoing.remove();
                if (result.getStatus() == SSLEngineResult.Status.CLOSED) throw new IOException("TLS engine closed");
                if (result.getStatus() == SSLEngineResult.Status.BUFFER_OVERFLOW) throw new IOException("TLS output overflow");
                output.flip();
                while (output.hasRemaining()) {
                    byte[] fragment = new byte[Math.min(MAX_RECORD_FRAGMENT, output.remaining())]; output.get(fragment); sendRecord.accept(fragment);
                }
                progress = result.bytesConsumed() > 0 || result.bytesProduced() > 0;
                if (progress || engine.getHandshakeStatus() != status) continue;
            }
            if (!progress) return;
        }
        if (!closed) throw new IOException("TLS progress budget exhausted");
    }
    private void fail(Throwable error) { if (!closed) { close(); failure.accept(error); } }
    public synchronized boolean ready() { return ready && !closed; }
    /** Needed at vanilla packet ordering barriers. No deferred TLS work may overtake game packets. */
    public synchronized boolean sendImmediate(Frames.Message message) {
        if(!ready()||delegated||!outgoing.isEmpty()||engine.getHandshakeStatus()!=SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING)return false;
        send(message);return !closed&&outgoing.isEmpty()&&!delegated;
    }
    @Override public synchronized void close() {
        if (closed) return;
        closed = true; engine.closeOutbound();
        outgoing.forEach(b -> Arrays.fill(b.array(), (byte)0)); outgoing.clear(); queuedBytes = 0;
        Arrays.fill(input.array(), (byte)0); Arrays.fill(output.array(), (byte)0); Arrays.fill(plaintext.array(), (byte)0); frames.clear();
    }
}
