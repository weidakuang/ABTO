package com.abto.core;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class FlightWindowTest {
    @Test void doesNotTreatIdleOrTeleportAsSustainedFlight() {
        var flight = new FlightWindow();
        assertFalse(flight.observe(0, 0, 0));
        assertFalse(flight.observe(1, 0, 100_000_000L));
        assertFalse(flight.observe(1, 0, 150_000_000L));
        assertTrue(flight.observe(2, -1, 300_000_000L));
        assertTrue(flight.observe(2, -1, 500_000_000L));
        assertFalse(flight.observe(2, -1, 661_000_000L));
        assertFalse(flight.observe(5, -1, 700_000_000L));
        assertTrue(flight.observe(9, -1, 900_000_000L));
        assertFalse(flight.observe(-1024, -8, 920_000_000L));
        assertFalse(flight.observe(-1023, -8, 940_000_000L));
    }

    @Test void protectsNearAndAgedInterestWithoutIncreasingCredits() {
        var flight = new FlightWindow();
        flight.observe(-2, 0, 0);
        flight.observe(-1, 0, 100_000_000L);
        assertTrue(flight.observe(0, 0, 200_000_000L));
        assertTrue(flight.receding(-8, 0, 12, 0));
        assertFalse(flight.receding(8, 0, 12, 0));
        assertFalse(flight.receding(-5, 1, 12, 0));
        assertFalse(flight.receding(-8, 0, 9, 0));
        assertFalse(flight.receding(-8, 0, 12, 3_000_000_000L));
        flight.observe(-1, 0, 300_000_000L);
        assertFalse(flight.receding(-8, 0, 12, 0));
        assertTrue(flight.receding(8, 0, 12, 0));
        flight.observe(-1, 0, 700_000_000L);
        assertFalse(flight.receding(8, 0, 12, 0));
    }
}
