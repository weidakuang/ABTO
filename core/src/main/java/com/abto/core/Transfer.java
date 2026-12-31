package com.abto.core;

import java.io.IOException;

/** Owner-thread state machine. No disk, no historic baselines, no client-to-world writes. */
public final class Transfer {
    public enum State { WAITING_PROOF, WAITING_INSTALL, COMPLETE, CANCELLED }
    private final Proof.Context context;
    private final long deadlineNanos;
    private Snapshot target;
    private State state = State.WAITING_PROOF;
    public Transfer(Proof.Context context, Snapshot target, long deadlineNanos) {
        this.context = context; this.target = target; this.deadlineNanos = deadlineNanos;
    }
    public boolean acceptProof(byte[] key, byte[] digest, byte[] mac, long nowNanos) throws IOException {
        require(State.WAITING_PROOF, nowNanos);
        if (!Proof.verify(key, context, digest, mac)) throw new IOException("unauthenticated proof");
        state = State.WAITING_INSTALL;
        return target.hasDigest(digest);
    }
    public void installed(byte[] digest, long nowNanos) throws IOException {
        require(State.WAITING_INSTALL, nowNanos);
        if (!target.hasDigest(digest)) throw new IOException("installation digest mismatch");
        target = null; state = State.COMPLETE;
    }
    private void require(State expected, long now) throws IOException {
        if (now >= deadlineNanos) { cancel(); throw new IOException("transfer expired"); }
        if (state != expected) throw new IOException("unexpected/duplicate transfer message: " + state);
    }
    public void cancel() { target = null; state = State.CANCELLED; }
    public boolean expired(long now) { return now >= deadlineNanos; }
    public State state() { return state; }
    public Proof.Context context() { return context; }
    public Snapshot target() { if (target == null) throw new IllegalStateException("released"); return target; }
}
