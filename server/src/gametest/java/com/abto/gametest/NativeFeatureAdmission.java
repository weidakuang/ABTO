package com.abto.gametest;

import java.util.*;
import java.util.function.ToIntFunction;
import net.minecraft.world.level.ChunkPos;

/** Experimental owner-thread admission metadata only. Active footprints remain
 * reserved until actual target drain, not subscriber cancellation or result.
 * Lower priority never bypasses a blocked higher-priority pending request. */
final class NativeFeatureAdmission {
    private final LinkedHashMap<ChunkPos,Integer> pending=new LinkedHashMap<>();
    private final Set<ChunkPos> active=new HashSet<>();
    private final List<Map<ChunkPos,Integer>> held=List.of(new HashMap<>(),new HashMap<>(),new HashMap<>());
    private final int[] radii,capacities;
    private final int window,capacity;
    private final boolean locality;
    NativeFeatureAdmission(int window,int capacity,int sourceHalo,boolean locality){
        if(window<1||capacity<window||sourceHalo<1||sourceHalo>2)throw new IllegalArgumentException("admission limits");
        this.window=window;this.capacity=capacity;this.locality=locality;
        radii=new int[]{2+sourceHalo,1+sourceHalo,1};capacities=new int[]{256,196,100};
    }
    void offer(ChunkPos pos,int priority){
        Objects.requireNonNull(pos);
        for(var corner:List.of(new ChunkPos(Math.addExact(pos.x(),radii[0]),Math.addExact(pos.z(),radii[0])),new ChunkPos(Math.subtractExact(pos.x(),radii[0]),Math.subtractExact(pos.z(),radii[0]))))
            if(!corner.isValid())throw new IllegalArgumentException("admission dependency outside world");
        if(active.contains(pos))throw new IllegalStateException("target still active");
        if(!pending.containsKey(pos)&&pending.size()+active.size()>=capacity)throw new IllegalStateException("admission metadata capacity");
        pending.put(pos,priority);
    }
    void reprioritize(ToIntFunction<ChunkPos> priority){pending.replaceAll((p,old)->priority.applyAsInt(p));}
    boolean cancelPending(ChunkPos pos){return pending.remove(pos)!=null;}
    int pending(){return pending.size();}
    int active(){return active.size();}
    int held(int kind){return held.get(kind).size();}
    ChunkPos poll(){
        if(active.size()>=window||pending.isEmpty())return null;
        int urgent=pending.values().stream().mapToInt(Integer::intValue).min().orElseThrow();
        ChunkPos best=null;int bestReuse=-1;
        for(var entry:pending.entrySet()){
            if(entry.getValue()!=urgent)continue;
            int reuse=0;boolean fits=true;
            for(int kind=0;kind<radii.length;kind++){
                int radius=radii[kind],missing=0;var map=held.get(kind);
                for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                    if(map.containsKey(new ChunkPos(entry.getKey().x()+x,entry.getKey().z()+z)))reuse++;
                    else missing++;
                }
                if(map.size()+missing>capacities[kind]){fits=false;break;}
            }
            if(fits&&(best==null||locality&&reuse>bestReuse)){best=entry.getKey();bestReuse=reuse;if(!locality)break;}
        }
        if(best==null)return null;
        pending.remove(best);active.add(best);adjust(best,1);return best;
    }
    void drained(ChunkPos pos){if(!active.remove(pos))throw new IllegalStateException("target not active");adjust(pos,-1);}
    private void adjust(ChunkPos pos,int delta){
        for(int kind=0;kind<radii.length;kind++){
            int radius=radii[kind];var map=held.get(kind);
            for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                var key=new ChunkPos(pos.x()+x,pos.z()+z);int next=map.getOrDefault(key,0)+delta;
                if(next<0)throw new IllegalStateException("negative dependency ownership");
                if(next==0)map.remove(key);else map.put(key,next);
            }
        }
    }
}
