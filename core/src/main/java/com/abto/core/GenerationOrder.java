package com.abto.core;

public enum GenerationOrder {
    ROW_MAJOR_V1(3, 0,1,2, 3,4,5, 6,7,8),
    COMPACT_V2(3, 0,1,2, 4,5,3, 7,6,8),
    TILED_V3(4, 5,1,3,4, 8,12,13,10, 11,14,15,9, 7,0,2,6);

    private final int period;
    private final int[] ranks;
    GenerationOrder(int period,int... ranks) {
        if(period<3||period>4||ranks.length!=period*period)throw new IllegalArgumentException("invalid decoration period");
        int mask=0;
        for(int rank:ranks) {
            if(rank<0||rank>=ranks.length||(mask&(1<<rank))!=0)throw new IllegalArgumentException("invalid decoration rank");
            mask|=1<<rank;
        }
        this.period=period;
        this.ranks=ranks;
    }
    public int period(){return period;}
    public int phaseIndex(int x,int z){return Math.floorMod(x,period)*period+Math.floorMod(z,period);}
    public int rank(int x,int z){return ranks[phaseIndex(x,z)];}
    public static int phase(int x,int z){return ROW_MAJOR_V1.phaseIndex(x,z);}
}
