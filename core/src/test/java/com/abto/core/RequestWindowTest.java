package com.abto.core;

import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RequestWindowTest {
    @Test void concurrentCompletionOrderIsNotRequestOrder() {
        var window=new RequestWindow();
        var first=new CompletableFuture<Long>();var second=new CompletableFuture<Long>();
        var firstResult=first.thenApply(window::observe);var secondResult=second.thenApply(window::observe);
        second.complete(2L);first.complete(1L);
        assertEquals(RequestWindow.Result.NEW,secondResult.join());
        assertEquals(RequestWindow.Result.NEW,firstResult.join());
        assertEquals(RequestWindow.Result.REPLAY,window.observe(1));
        assertEquals(RequestWindow.Result.REPLAY,window.observe(2));
    }
    @Test void largeGapsStayBoundedAndVeryOldOffersCanFallBack() {
        var window=new RequestWindow();
        assertEquals(RequestWindow.Result.NEW,window.observe(1000));
        assertEquals(RequestWindow.Result.NEW,window.observe(937));
        assertEquals(RequestWindow.Result.TOO_OLD,window.observe(936));
        assertEquals(RequestWindow.Result.REPLAY,window.observe(937));
        assertEquals(RequestWindow.Result.NEW,window.observe(Long.MAX_VALUE));
        assertEquals(RequestWindow.Result.TOO_OLD,window.observe(1000));
        assertEquals(RequestWindow.Result.REPLAY,window.observe(Long.MAX_VALUE));
        assertThrows(IllegalArgumentException.class,()->window.observe(0));
        assertThrows(IllegalArgumentException.class,()->window.observe(-1));
    }
}
