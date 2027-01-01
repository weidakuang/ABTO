package com.abto.core;

/** Owner-thread policy. Only the first tracked center after a discontinuity
 * may trade a verified recovery for the cold dependency walk. */
public final class ArrivalPolicy {
    private static final long COOLDOWN=2_000_000_000L, EXPIRY=3_000_000_000L;
    private final boolean enabled;
    private boolean seen,available,used;
    private long observed,last;
    private int x,z,previousX,previousZ;
    public ArrivalPolicy(){this(!Boolean.getBoolean("abto.dualOnly"));}
    public ArrivalPolicy(boolean enabled){this.enabled=enabled;}
    public void observe(int cx,int cz,int radius,long now){
        if(!enabled)return;
        if(!seen||Math.max(Math.abs((long)cx-previousX),Math.abs((long)cz-previousZ))>2L*(radius+1L)){
            x=cx;z=cz;observed=now;available=true;
        }
        else if(cx!=x||cz!=z)available=false;
        previousX=cx;previousZ=cz;seen=true;
    }
    public boolean take(int cx,int cz,long now){
        if(!available||cx!=x||cz!=z||now-observed>EXPIRY||used&&now-last<COOLDOWN)return false;
        last=now;used=true;available=false;return true;
    }
}
