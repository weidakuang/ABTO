package com.abto.core;

public final class FrontierPolicy {
    public static final int AHEAD=72;
    private static final long TIMEOUT=6_000_000_000L;
    private final int max;
    private final int[] counts;
    private int radius=5,remaining=-1;
    private long progress;

    public FrontierPolicy(int max,long now){
        if(max<10||max>32)throw new IllegalArgumentException("view distance");
        this.max=max;counts=new int[max+3];progress=now;
    }
    public static boolean disjoint(int x,int z,int nextX,int nextZ,int view){
        return view>=10 && view<=32 && Math.max(Math.abs((long)x-nextX),Math.abs((long)z-nextZ))>2L*(view+1);
    }
    public int radius(){return radius;}
    public boolean restore(int view,int players,boolean stationary,long now){
        return view!=max||players!=1||!stationary||now-progress>=TIMEOUT;
    }
    public boolean begin(int pending,long now){
        if(pending==remaining)return false;
        if(remaining<0||pending<remaining)progress=now;
        remaining=pending;
        java.util.Arrays.fill(counts,0);
        return true;
    }
    public void record(int ring){
        if(ring>=0&&ring<counts.length)counts[ring]++;
    }
    public int advance(){
        if(remaining<=AHEAD)return radius=max;
        int n=0;
        for(int r=0;r<counts.length;r++){
            n+=counts[r];
            if(n>=AHEAD)return radius=Math.clamp(r-1,radius,max);
        }
        return radius=max;
    }
}
