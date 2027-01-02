package com.abto.core;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DemandAdmissionTest {
    record Ticket(long pos, boolean waiting, boolean urgent) {}

    @Test void selectedWindowMatchesSortedOffers() {
        var random = new Random(0x215EED);
        for (int trial = 0; trial < 1024; trial++) {
            var rank = new LinkedHashMap<Long,Integer>();
            var tracked = new HashMap<Long,Ticket>();
            int count = random.nextInt(ChunkDemand.MAX_POSITIONS + 1);
            for (int i = 0; i < count; i++) {
                long p = random.nextLong();
                rank.put(p, i);
                if (random.nextInt(5) != 0)
                    tracked.put(p, new Ticket(p, random.nextBoolean(), random.nextInt(7) == 0));
            }
            tracked.put(1L, new Ticket(1L, true, true));
            int capacity = random.nextInt(65);
            int ordinary = random.nextInt(70) - 5;
            var sorted = tracked.values().stream()
                .filter(t -> t.waiting() && rank.containsKey(t.pos()))
                .sorted(Comparator.comparingInt((Ticket t) -> t.urgent() ? 0 : 1)
                    .thenComparingInt(t -> rank.get(t.pos()))).toList();
            var expected = new ArrayList<Ticket>();
            for (var ticket : sorted) {
                if (expected.size() >= capacity || (!ticket.urgent() && expected.size() >= ordinary)) break;
                expected.add(ticket);
            }
            assertEquals(expected, ChunkDemand.admission(rank.sequencedKeySet(), tracked,
                Ticket::waiting, Ticket::urgent, capacity, ordinary), "trial " + trial);
        }
    }

    @Test void urgentRequestsCannotLendSpareCreditsToOrdinaryRequests() {
        var order = new LinkedHashSet<>(List.of(8L, 6L, 4L, 2L));
        var tasks = Map.of(8L, 8, 6L, 6, 4L, 4, 2L, 2);
        assertEquals(List.of(4, 2, 8), ChunkDemand.admission(order, tasks, t -> true, t -> t <= 4, 4, 3));
        assertEquals(List.of(4, 2), ChunkDemand.admission(order, tasks, t -> true, t -> t <= 4, 4, 0));
        assertEquals(List.of(4), ChunkDemand.admission(order, tasks, t -> true, t -> t <= 4, 1, 4));
    }

    @Test void creditsRemainOwnedUntilExplicitRelease() {
        var workers = new WorkCredits(2);
        assertEquals(2, workers.remaining());
        assertTrue(workers.reserve(1, 31));
        assertFalse(workers.reserve(1, 32));
        assertTrue(workers.reserve(2, 33));
        assertEquals(0, workers.remaining());
        assertFalse(workers.reserve(3, 34));
        assertNull(workers.release(3));
        assertEquals(0, workers.remaining());
        assertEquals(31L, workers.release(1));
        assertEquals(1, workers.remaining());
        workers.clear();
        assertEquals(2, workers.remaining());
    }
}
