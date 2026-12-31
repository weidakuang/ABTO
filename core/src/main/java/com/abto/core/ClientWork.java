package com.abto.core;

import java.io.IOException;

/** Bounded diagnostic vocabulary. Client claims never authorize or mutate server terrain. */
public enum ClientWork {
    RECEIVED, GENERATED, FAILED, REJECTED_BUSY, REJECTED_CONTEXT,
    NATIVE_REPLACED, CANCELLED, PREVIEW_SHOWN, PREVIEW_REVOKED, CONFIRMED;
    public byte[] encode(){return new byte[]{(byte)ordinal()};}
    public static ClientWork decode(byte[] body)throws IOException {
        if(body.length!=1||(body[0]&255)>=values().length)throw new IOException("invalid client work report");
        return values()[body[0]&255];
    }
}
