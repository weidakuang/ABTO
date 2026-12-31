package com.abto.core;

/** Bounded replay detection for asynchronously completed offers; confined to the packet owner. */
public final class RequestWindow {
    public enum Result { NEW, REPLAY, TOO_OLD }
    private long highest;
    private long seen;

    public Result observe(long request) {
        if(request<=0)throw new IllegalArgumentException("request must be positive");
        if(request>highest) {
            long gap=request-highest;
            seen=gap>=Long.SIZE?1L:(seen<<gap)|1L;
            highest=request;
            return Result.NEW;
        }
        long distance=highest-request;
        if(distance>=Long.SIZE)return Result.TOO_OLD;
        long bit=1L<<distance;
        if((seen&bit)!=0)return Result.REPLAY;
        seen|=bit;
        return Result.NEW;
    }
}
