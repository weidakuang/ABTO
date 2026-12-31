package com.abto.minecraft;

import com.abto.core.InheritedPriorities;
import com.abto.core.GenerationOrder;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.*;

/** Priority-only expansion of existing dependencies; never creates tickets or chunks. */
public final class WorldgenPriorities {
    // Synthetic request kind only; expanded results always contain native stages.
    private static final int SEND_READY=ChunkStatus.getStatusList().size();
    private record Node(ServerLevel level,int x,int z,int stage){
        @Override public int hashCode(){
            int h=level.hashCode() ^ x*0x9e3779b9 ^ z*0x85ebca6b ^ stage*0xc2b2ae35;
            return h^(h>>>16);
        }
    }
    private static volatile InheritedPriorities<Node> priorities;
    private static ExecutorService calculator;
    private WorldgenPriorities(){}
    static synchronized void start(){
        if(priorities!=null)return;
        calculator=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("ABTO-priority-planner").factory());
        priorities=new InheritedPriorities<>(calculator,WorldgenPriorities::expand,C2meGeneration::refreshPriorities,
            error->com.mojang.logging.LogUtils.getLogger().error("ABTO advisory priority calculation failed",error));
    }
    static synchronized void stop(){
        var old=priorities;priorities=null;if(old!=null)old.close();
        if(calculator!=null)calculator.shutdown();calculator=null;
    }
    public static void remove(Object owner){var p=priorities;if(p!=null)p.remove(owner);}
    /** Native prepareTickingChunk waits for FULL in a 3x3 neighborhood before
     * postprocessing and onChunkReadyToSend. That lifecycle dependency is not
     * an edge in the generation pyramid for a single FULL center. Propagate the
     * target's urgency through all nine existing prerequisites, without tickets.
     */
    public static void updateReadyToSend(Object owner,ServerLevel level,Collection<Long> positions,int centerX,int centerZ){
        var p=priorities;if(p==null)return;
        if(!(level.getChunkSource().getGenerator() instanceof OrderedNoiseGenerator)){p.remove(owner);return;}
        var roots=new HashMap<Node,Integer>();int targets=0;
        for(long position:positions){
            if(targets++==256)break;
            int x=(int)position,z=(int)(position>>32);
            if(!new ChunkPos(x,z).isValid())continue;
            long distance=Math.max(Math.abs((long)x-centerX),Math.abs((long)z-centerZ));
            int score=distance<=3?-128+(int)distance:-64+(int)Math.min(distance,63);
            roots.merge(new Node(level,x,z,SEND_READY),score,Math::min);
        }
        // Keep the existing 256 request bound. Lifecycle neighbors are expanded
        // by the planner under its shared 65,536-node bound, not as more requests.
        p.replace(owner,roots);
    }
    public static void update(Object owner,ServerLevel level,Collection<Long> positions,int centerX,int centerZ,boolean full){
        var p=priorities;if(p==null)return;
        if(!(level.getChunkSource().getGenerator() instanceof OrderedNoiseGenerator)){p.remove(owner);return;}
        var roots=new HashMap<Node,Integer>();int stage=(full?ChunkStatus.FULL:ChunkStatus.INITIALIZE_LIGHT).getIndex();
        for(long position:positions){
            int x=(int)position,z=(int)(position>>32);
            int distance=Math.max(Math.abs(x-centerX),Math.abs(z-centerZ));
            int score=distance<=3?-128+distance:-64+Math.min(distance,63);
            roots.put(new Node(level,x,z,stage),score);
            if(roots.size()==256)break;
        }
        p.replace(owner,roots);
    }
    public static int priority(ServerLevel level,int x,int z,ChunkStatus status){
        var p=priorities;return p==null?Integer.MAX_VALUE:p.priority(new Node(level,x,z,status.getIndex()));
    }
    /** Advisory roots for an already admitted stage, such as isolated CARVERS
     * bases. Does not request chunks, advance statuses, or grant world access. */
    public static void updatePrerequisites(Object owner,ServerLevel level,Map<Long,Integer> scores,ChunkStatus status){
        Objects.requireNonNull(status);var snapshot=Map.copyOf(scores);
        if(snapshot.size()>256||status==ChunkStatus.EMPTY)throw new IllegalArgumentException("invalid prerequisite priority roots");
        for(long position:snapshot.keySet())if(!new ChunkPos((int)position,(int)(position>>32)).isValid())throw new IllegalArgumentException("priority coordinate outside world");
        var p=priorities;if(p==null)return;
        if(!(level.getChunkSource().getGenerator() instanceof OrderedNoiseGenerator)){p.remove(owner);return;}
        var roots=new HashMap<Node,Integer>();
        snapshot.forEach((position,score)->{if(score!=Integer.MAX_VALUE)roots.put(new Node(level,(int)(long)position,(int)(position>>32),status.getIndex()),score);});
        p.replace(owner,roots);
    }
    private static Map<Node,Integer> expand(Map<Node,Integer> roots){
        long started=System.nanoTime();
        var byLevel=new IdentityHashMap<ServerLevel,Expansion>();
        // Merge most urgent roots first. Every plan is the exact transitive closure
        // of the native pyramid plus this world's ordered edges; shared prerequisites keep the minimum.
        var ordered=roots.entrySet().stream().sorted(Map.Entry.comparingByValue()).toList();
        int remaining=65536;
        for(var root:ordered){
            var key=root.getKey();int priority=root.getValue();
            var expansion=byLevel.computeIfAbsent(key.level,ignored->new Expansion());
            expansion.limit=expansion.count+remaining;
            int beforeCount=expansion.count;
            var order=((OrderedNoiseGenerator)key.level.getChunkSource().getGenerator()).generationOrder();
            if(key.stage==SEND_READY){
                for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                    var neighbor=new ChunkPos(key.x+dx,key.z+dz);
                    if(neighbor.isValid())includePlan(expansion,neighbor.x(),neighbor.z(),ChunkStatus.FULL.getIndex(),priority,order);
                }
            }else includePlan(expansion,key.x,key.z,key.stage,priority,order);
            remaining-=expansion.count-beforeCount;
        }
        var result=HashMap.<Node,Integer>newHashMap(65536-remaining);
        byLevel.forEach((level,expansion)->{
            for(int stage=1;stage<expansion.visited.length;stage++) {
                var entries=expansion.visited[stage].long2IntEntrySet().fastIterator();
                while(entries.hasNext()){
                    var entry=entries.next();long position=entry.getLongKey();
                    result.put(new Node(level,(int)position,(int)(position>>32),stage),entry.getIntValue());
                }
            }
        });
        Measurements.pipeline("priority_expanded",started);return result;
    }
    private static void includePlan(Expansion expansion,int x,int z,int stage,int priority,GenerationOrder order){
        var plan=plan(stage,order.phaseIndex(x,z),order);
        if((long)x-plan.radius<Integer.MIN_VALUE||(long)x+plan.radius>Integer.MAX_VALUE
            ||(long)z-plan.radius<Integer.MIN_VALUE||(long)z+plan.radius>Integer.MAX_VALUE){

            expansion.admit(x,z,stage,priority);visitDependencies(expansion,priority,order);
        }else if(expansion.assign(x,z,stage,priority))for(int i=0;i<plan.positions.length;i++) {
            long offset=plan.positions[i];
            expansion.assign(x+(int)offset,z+(int)(offset>>32),plan.stages[i],priority);
        }
    }
    // Rules-only topology: no seeds, world references, chunk data or completed jobs.
    private record Plan(long[] positions,int[] stages,int radius){}
    private static final int ORDER_COUNT=GenerationOrder.values().length;
    private static final ConcurrentHashMap<Integer,Plan> PLANS=new ConcurrentHashMap<>();
    private static Plan plan(int stage,int phase,GenerationOrder order){
        if(stage<0||stage>=ChunkStatus.getStatusList().size()||phase<0||phase>=order.period()*order.period())throw new IllegalArgumentException("priority topology key");
        int key=(stage*ORDER_COUNT+order.ordinal())*16+phase;
        return PLANS.computeIfAbsent(key,ignored->buildPlan(stage,phase,order));
    }
    private static Plan buildPlan(int rootStage,int phase,GenerationOrder order){
        int originX=phase/order.period(),originZ=phase%order.period();
        var expansion=new Expansion();expansion.limit=65536;
        expansion.admit(originX,originZ,rootStage,0);
        visitDependencies(expansion,0,order);
        // Refuse a silently truncated plan if future Minecraft dependency rules outgrow this bound.
        if(expansion.count>=expansion.limit)throw new IllegalStateException("priority topology exceeds limit");
        var positions=new long[expansion.count];var stages=new int[expansion.count];int index=0,radius=0;
        for(int stage=1;stage<expansion.visited.length;stage++){
            var entries=expansion.visited[stage].keySet().iterator();
            while(entries.hasNext()){
                long position=entries.nextLong();positions[index]=ChunkPos.pack((int)position-originX,(int)(position>>32)-originZ);
                radius=Math.max(radius,Math.max(Math.abs((int)positions[index]),Math.abs((int)(positions[index]>>32))));
                stages[index++]=stage;
            }
        }
        return new Plan(positions,stages,radius);
    }
    private static void visitDependencies(Expansion expansion,int priority,GenerationOrder order){
        while(!expansion.positions.isEmpty()){
            long position=expansion.positions.removeLong(expansion.positions.size()-1);
            int stage=expansion.stages.removeInt(expansion.stages.size()-1);
            int nx=(int)position,nz=(int)(position>>32);
            var status=ChunkStatus.getStatusList().get(stage);
            var dependencies=ChunkPyramid.GENERATION_PYRAMID.getStepTo(status).directDependencies();
            if(dependencies.size()>0)for(int dx=-dependencies.getRadius();dx<=dependencies.getRadius();dx++)
                for(int dz=-dependencies.getRadius();dz<=dependencies.getRadius();dz++)
                    expansion.admit(nx+dx,nz+dz,dependencies.get(Math.max(Math.abs(dx),Math.abs(dz))).getIndex(),priority);
            if(status==ChunkStatus.FEATURES||status==ChunkStatus.INITIALIZE_LIGHT){
                boolean features=status==ChunkStatus.FEATURES;int radius=features?2:1;
                for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
                    int x=nx+dx,z=nz+dz;
                    if(dx==0&&dz==0||features&&order.rank(x,z)>=order.rank(nx,nz))continue;
                    expansion.admit(x,z,ChunkStatus.FEATURES.getIndex(),priority);
                }
            }
        }
    }
    private static final class Expansion {
        final Long2IntOpenHashMap[] visited=new Long2IntOpenHashMap[ChunkStatus.getStatusList().size()];
        final LongArrayList positions=new LongArrayList();
        final IntArrayList stages=new IntArrayList();
        private final long[] nearby=new long[visited.length*256];
        private int originX,originZ;
        int count,limit;
        Expansion(){for(int i=0;i<visited.length;i++){visited[i]=new Long2IntOpenHashMap();visited[i].defaultReturnValue(Integer.MAX_VALUE);}}
        void admit(int x,int z,int stage,int priority){
            if(assign(x,z,stage,priority)){positions.add(ChunkPos.pack(x,z));stages.add(stage);}
        }
        boolean assign(int x,int z,int stage,int priority){
            if(stage==0||count>=limit||priority==Integer.MAX_VALUE)return false;
            if(count==0){originX=x-64;originZ=z-64;}
            int dx=x-originX,dz=z-originZ;
            long position=ChunkPos.pack(x,z);
            // Roots are expanded in ascending score order, so the first visit wins.
            if(((dx|dz) & ~127)==0){
                int word=stage*256+dz*2+(dx>>>6);
                long bit=1L<<(dx&63);
                if((nearby[word]&bit)!=0)return false;
                nearby[word]|=bit;
                visited[stage].put(position,priority);
            }else if(visited[stage].putIfAbsent(position,priority)!=Integer.MAX_VALUE)return false;
            count++;return true;
        }
    }
}
