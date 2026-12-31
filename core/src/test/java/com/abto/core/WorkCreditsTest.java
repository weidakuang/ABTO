package com.abto.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorkCreditsTest {
    @Test void cancellationsCannotOverbookAndDuplicateReleasesCannotMintCapacity() {
        var credits=new WorkCredits(4);
        for(long id=1;id<=4;id++)assertTrue(credits.reserve(id,id*10));
        assertFalse(credits.available());assertFalse(credits.reserve(5,50));
        assertNull(credits.release(900));assertFalse(credits.available());
        assertEquals(10L,credits.release(1));assertNull(credits.release(1));
        assertTrue(credits.reserve(5,50));assertFalse(credits.reserve(6,60));
        credits.clear();assertEquals(0,credits.size());assertTrue(credits.available());
    }
    @Test void diagnosticReportsRejectMalformedOrUnboundedPayloads() throws Exception {
        for(var event:ClientWork.values())assertEquals(event,ClientWork.decode(event.encode()));
        assertThrows(java.io.IOException.class,()->ClientWork.decode(new byte[0]));
        assertThrows(java.io.IOException.class,()->ClientWork.decode(new byte[]{0,0}));
        assertThrows(java.io.IOException.class,()->ClientWork.decode(new byte[]{(byte)255}));
    }
}
