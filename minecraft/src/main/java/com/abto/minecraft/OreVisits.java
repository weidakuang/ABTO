package com.abto.minecraft;

public final class OreVisits extends java.util.BitSet {
    private final long[] seen;

    public OreVisits(int capacity){
        super(0);
        if(capacity<0)throw new NegativeArraySizeException();
        seen=new long[(int)((capacity+63L)>>>6)];
    }
    @Override public boolean get(int bit){
        int i=bit>>>6;
        return i<seen.length?(seen[i]&(1L<<bit))!=0:super.get(bit);
    }
    @Override public void set(int bit){
        int i=bit>>>6;
        if(i<seen.length)seen[i]|=1L<<bit;
        else super.set(bit);
    }
}
