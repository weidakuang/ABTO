package com.abto.core;

import java.util.ArrayDeque;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Deliver promptly on one owner, with a bounded queue and a budget replenished by game ticks. */
public final class OwnerMailbox<T> implements AutoCloseable {
    @FunctionalInterface public interface Handler<T>{void accept(T value)throws Exception;}
    private final int capacity,perTick;
    private final Executor owner;
    private final Handler<T> handler;
    private final Consumer<Throwable> failure;
    private final ArrayDeque<T> queued=new ArrayDeque<>();
    private int remaining;
    private boolean scheduled,closed;

    public OwnerMailbox(int capacity,int perTick,Executor owner,Handler<T> handler,Consumer<Throwable> failure){
        if(capacity<1||perTick<1)throw new IllegalArgumentException("invalid mailbox limit");
        this.capacity=capacity;this.perTick=perTick;this.remaining=perTick;
        this.owner=owner;this.handler=handler;this.failure=failure;
    }
    public void submit(T value){
        boolean dispatch;
        synchronized(this){
            if(closed)return;
            if(queued.size()>=capacity)throw new RejectedExecutionException("ABTO inbound queue limit");
            queued.addLast(value);dispatch=scheduleNeeded();
        }
        if(dispatch)dispatch();
    }
    /** Called by the owner exactly once per game tick; a busy peer cannot buy extra work by sending more records. */
    public void nextTick(){
        boolean dispatch;
        synchronized(this){if(closed)return;remaining=perTick;dispatch=scheduleNeeded();}
        if(dispatch)dispatch();
    }
    private boolean scheduleNeeded(){
        if(scheduled||closed||remaining==0||queued.isEmpty())return false;
        scheduled=true;return true;
    }
    private void dispatch(){
        try{owner.execute(this::drain);}catch(Throwable error){close();failure.accept(error);}
    }
    private void drain(){
        while(true){
            T value;
            synchronized(this){
                // Mark idle under the same lock as submission so no arrival loses its wakeup.
                if(closed||remaining==0||queued.isEmpty()){scheduled=false;return;}
                value=queued.removeFirst();remaining--;
            }
            try{handler.accept(value);}catch(Throwable error){close();failure.accept(error);return;}
        }
    }
    @Override public synchronized void close(){closed=true;queued.clear();}
}
