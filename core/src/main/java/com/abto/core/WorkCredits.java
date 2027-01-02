package com.abto.core;

import java.util.*;

/** Owner-thread reservations. Cancelling a network request does not free a worker reservation. */
public final class WorkCredits {
    private final int limit;
    private final Map<Long,Long> reserved=new HashMap<>();
    public WorkCredits(int limit){if(limit<1)throw new IllegalArgumentException();this.limit=limit;}
    public boolean available(){return reserved.size()<limit;}
    public boolean reserve(long id,long started){if(id<=0||reserved.containsKey(id)||!available())return false;reserved.put(id,started);return true;}
    public Long started(long id){return reserved.get(id);}
    public Long release(long id){return reserved.remove(id);}
    public int size(){return reserved.size();}
    public int remaining(){return limit-reserved.size();}
    public void clear(){reserved.clear();}
}
