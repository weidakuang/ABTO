package com.abto.core;

/** Per-player timing for reserving transfer capacity during sustained movement. */
public final class FlightWindow {
    private static final long STEP = 360_000_000L;
    private static final long AGE_LIMIT = 3_000_000_000L;
    private boolean initialized, stepped, moving;
    private int x, z, dx, dz, lead;
    private long last;

    public boolean observe(int cx, int cz, long now) {
        if (!initialized) {
            initialized = true;
        } else if (cx != x || cz != z) {
            long distance = Math.max(Math.abs((long) cx - x), Math.abs((long) cz - z));
            moving = distance <= 8 && stepped && now - last <= STEP;
            dx = Integer.compare(cx, x);
            dz = Integer.compare(cz, z);
            if (moving) lead = (int)Math.clamp(750_000_000L * distance / Math.max(1L, now - last), 1L, 8L);
            stepped = distance <= 8;
            last = now;
        } else if (now - last > STEP) {
            stepped = moving = false;
        }
        x = cx;
        z = cz;
        return moving;
    }

    /** Ignore only a receding edge that is likely to leave the view before acceptance. */
    public boolean receding(int cx, int cz, int radius, long age) {
        if (!moving || age >= AGE_LIMIT || radius < 10) return false;
        long rx = (long)cx - x, rz = (long)cz - z;
        if (Math.max(Math.abs(rx), Math.abs(rz)) <= 5 || rx*dx + rz*dz >= 0) return false;
        int ahead = Math.min(lead, radius / 2);
        long u = Math.max(0L, Math.abs(rx - dx*ahead) - 1L);
        long v = Math.max(0L, Math.abs(rz - dz*ahead) - 1L);
        if (u >= radius || v >= radius) return true;
        return u*u + v*v >= (long)radius * radius;
    }
}
