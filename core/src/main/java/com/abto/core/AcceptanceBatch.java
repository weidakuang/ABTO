package com.abto.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** One owner-thread native send pass. Only adjacent, already-verified accepts can share a record. */
public final class AcceptanceBatch {
    private final Consumer<List<Frames.Message>> sink;
    private ArrayList<Frames.Message> queued;
    private boolean active;

    public AcceptanceBatch(Consumer<List<Frames.Message>> sink) {
        this.sink = sink;
    }

    public void begin() {
        finish();
        active = true;
    }

    public boolean append(Frames.Message message) {
        if (!active || message.type() != Frames.ACCEPT) {
            flush();
            return false;
        }
        if (queued == null) queued = new ArrayList<>();
        queued.add(message);
        if (queued.size() == Protocol.MAX_CANDIDATE_WINDOW) flush();
        return true;
    }

    public void flush() {
        if (queued == null) return;
        var group = queued;
        queued = null;
        sink.accept(group);
    }

    public void finish() {
        active = false;
        flush();
    }
}
