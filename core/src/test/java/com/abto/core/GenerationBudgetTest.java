package com.abto.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GenerationBudgetTest {
    @Test void slowClientCannotHoldTerrainForFifteenSeconds() {
        var budget=new GenerationBudget(750);long start=1000;
        assertTrue(budget.mayOffer(start));
        assertFalse(budget.expired(start+749_999_999,budget.deadline(start)));
        assertTrue(budget.expired(start+750_000_000,budget.deadline(start)));
        budget.slow(start+750_000_000);
        assertFalse(budget.mayOffer(start+10_749_999_999L));
        assertTrue(budget.mayOffer(start+10_750_000_000L));
    }
    @Test void monotonicClockMayBeNegativeOrWrap() {
        var budget=new GenerationBudget(750);
        assertTrue(budget.mayOffer(-1_000_000_000));
        long start=Long.MAX_VALUE-100;
        assertFalse(budget.expired(start,budget.deadline(start)));
        assertTrue(budget.expired(start+750_000_000,budget.deadline(start)));
        budget.slow(start);assertFalse(budget.mayOffer(start+1));
        assertTrue(budget.mayOffer(start+10_000_000_000L));
    }
}
