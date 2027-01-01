package com.abto.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ArrivalPolicyTest {
    @Test void coldCenterOnlyOnceAndNotWhileWalking() {
        var policy = new ArrivalPolicy(true);
        assertFalse(policy.take(0,0,0));
        policy.observe(-20,10,12,1);
        assertFalse(policy.take(-20,9,2));
        assertTrue(policy.take(-20,10,3));
        policy.observe(-20,10,12,4);
        assertFalse(policy.take(-20,10,2_500_000_000L));
        for(int x=-19;x<100;x++){
            policy.observe(x,10,12,3_000_000_000L+x);
            assertFalse(policy.take(x,10,3_000_000_000L+x));
        }
    }
    @Test void disjointJumpIsRateLimitedAndStaleRequestsExpire() {
        var p = new ArrivalPolicy(true);
        p.observe(Integer.MIN_VALUE,4,12,-100);
        assertTrue(p.take(Integer.MIN_VALUE,4,-99));
        p.observe(Integer.MAX_VALUE,4,12,1);
        assertFalse(p.take(Integer.MAX_VALUE,4,2));
        assertTrue(p.take(Integer.MAX_VALUE,4,2_000_000_000L));
        p.observe(0,0,12,3_000_000_000L);
        assertFalse(p.take(0,0,6_000_000_001L));
        p.observe(26,0,12,7_000_000_000L);
        assertFalse(p.take(26,0,7_000_000_001L));
        p.observe(53,0,12,7_000_000_002L);
        assertTrue(p.take(53,0,7_000_000_003L));
    }
    @Test void abandonColdCenterOnMovementOrOptOut() {
        var p = new ArrivalPolicy(true);
        p.observe(-3,7,8,0);
        p.observe(-3,8,8,1);
        assertFalse(p.take(-3,7,2));
        assertFalse(p.take(-3,8,2));
        var off = new ArrivalPolicy(false);
        off.observe(35,76,3,0);
        assertFalse(off.take(35,76,1));
    }
}
