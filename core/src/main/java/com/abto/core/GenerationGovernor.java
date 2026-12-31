package com.abto.core;

/** Owner-thread soft admission control. It is neither an OS CPU quota nor task
 * preemption. One worker always remains eligible so dependencies can drain. */
public final class GenerationGovernor {
    private static final long SECOND=1_000_000_000L;
    private final int maximum;
    private final long target,recoveryThreshold;
    private int limit;
    private boolean decided,healthy;
    private long lastDecision,healthySince;
    public GenerationGovernor(int maximum,int targetMspt){
        if(maximum<1||maximum>16||targetMspt<10||targetMspt>45)throw new IllegalArgumentException("generation governor limits");
        this.maximum=maximum;limit=maximum;target=targetMspt*1_000_000L;recoveryThreshold=(targetMspt-10)*1_000_000L;
    }
    public int limit(){return limit;}
    public int sample(long averageTickNanos,long now){
        if(averageTickNanos<0)return limit;
        if(averageTickNanos>=target){
            healthy=false;
            if(!decided||now-lastDecision>=SECOND){limit=Math.max(1,limit/2);lastDecision=now;decided=true;}
        }else if(averageTickNanos<=recoveryThreshold){
            if(!healthy){healthy=true;healthySince=now;}
            if(limit<maximum&&now-healthySince>=5*SECOND&&(!decided||now-lastDecision>=SECOND)){
                limit++;lastDecision=now;decided=true;healthySince=now;
            }
        }else healthy=false;
        return limit;
    }
}
