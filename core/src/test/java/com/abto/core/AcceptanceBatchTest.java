package com.abto.core;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class AcceptanceBatchTest {
    private Frames.Message accept(int id) {
        return new Frames.Message(Frames.ACCEPT, id, new byte[32]);
    }

    @Test void nativeAndProtocolUpdatesRemainOrdered() {
        List<List<Frames.Message>> groups = new ArrayList<>();
        var b = new AcceptanceBatch(groups::add);
        assertFalse(b.append(accept(1)));
        b.begin();
        var a = accept(2);
        var next = accept(3);
        assertTrue(b.append(a));
        assertTrue(b.append(next));
        assertTrue(groups.isEmpty());
        b.flush();
        assertEquals(List.of(List.of(a, next)), groups);
        var third = accept(4);
        assertTrue(b.append(third));
        assertFalse(b.append(new Frames.Message(Frames.CANCEL, 5, new byte[0])));
        assertEquals(List.of(third), groups.getLast());
        b.finish();
        b.finish();
        assertEquals(2, groups.size());
        assertFalse(b.append(accept(6)));
    }

    @Test void boundariesNeverLeakAcrossPasses() {
        List<Integer> sizes = new ArrayList<>();
        var b = new AcceptanceBatch(group -> sizes.add(group.size()));
        b.begin();
        for (int id = 1; id <= 65; id++) assertTrue(b.append(accept(id)));
        assertEquals(List.of(64), sizes);
        b.begin();
        assertEquals(List.of(64, 1), sizes);
        b.append(accept(66));
        b.finish();
        assertEquals(List.of(64, 1, 1), sizes);
    }
}
