package com.abto.gametest;

import java.lang.management.ManagementFactory;

/** Test-only opt-in current-thread CPU counter; never used for world semantics. */
final class NativeFeatureTiming {
    private static final java.lang.management.ThreadMXBean BEAN=ManagementFactory.getThreadMXBean();
    static volatile boolean enabled;
    static void enable(){if(!BEAN.isCurrentThreadCpuTimeSupported())throw new AssertionError("CPU timing unavailable");if(!BEAN.isThreadCpuTimeEnabled())BEAN.setThreadCpuTimeEnabled(true);enabled=true;}
    static long now(){return enabled?BEAN.getCurrentThreadCpuTime():0;}
}
