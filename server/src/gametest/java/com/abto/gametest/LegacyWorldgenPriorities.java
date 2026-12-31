package com.abto.gametest;

import com.abto.minecraft.*;

import com.abto.core.InheritedPriorities;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.*;

/** Frozen 046 planner for test-only CPU/allocation comparison. Never registered or packaged. */
public final class LegacyWorldgenPriorities {
    private record Node(ServerLevel level,int x,int z,int stage){}
    private static volatile InheritedPriorities<Node> priorities;
    private static ExecutorService calculator;
    private LegacyWorldgenPriorities(){}
    static synchronized void start(){
        if(priorities!=null)return;
        calculator=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("ABTO-priority-planner").factory());
        priorities=new InheritedPriorities<>(calculator,LegacyWorldgenPriorities::expand,C2meGeneration::refreshPriorities,
            error->com.mojang.logging.LogUtils.getLogger().error("ABTO advisory priority calculation failed",error));
    }
    static synchronized void stop(){
        var old=priorities;priorities=null;if(old!=null)old.close();
        if(calculator!=null)calculator.shutdown();calculator=null;
    }
    public static void remove(Object owner){var p=priorities;if(p!=null)p.remove(owner);}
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
    private static Map<Node,Integer> expand(Map<Node,Integer> roots){
        long started=System.nanoTime();
        var byLevel=new IdentityHashMap<ServerLevel,Expansion>();
        // Expand the most urgent roots first. Shared prerequisites are then visited
        // once at their best priority. Mark on enqueue, not on pop: a native stage
        // can have hundreds of edges into the same already-admitted dependencies.
        var ordered=roots.entrySet().stream().sorted(Map.Entry.comparingByValue()).toList();
        int remaining=65536;
        for(var root:ordered){
            var key=root.getKey();int priority=root.getValue();
            var expansion=byLevel.computeIfAbsent(key.level,ignored->new Expansion());
            expansion.limit=expansion.count+remaining;
            int beforeCount=expansion.count;
            expansion.admit(key.x,key.z,key.stage,priority);
            while(!expansion.positions.isEmpty()){
                long position=expansion.positions.removeLong(expansion.positions.size()-1);
                int stage=expansion.stages.removeInt(expansion.stages.size()-1);
                int nx=(int)position,nz=(int)(position>>32);
                var status=ChunkStatus.getStatusList().get(stage);
                var dependencies=ChunkPyramid.GENERATION_PYRAMID.getStepTo(status).directDependencies();
                if(dependencies.size()>0)for(int dx=-dependencies.getRadius();dx<=dependencies.getRadius();dx++)
                    for(int dz=-dependencies.getRadius();dz<=dependencies.getRadius();dz++){
                        int before=dependencies.get(Math.max(Math.abs(dx),Math.abs(dz))).getIndex();
                        expansion.admit(nx+dx,nz+dz,before,priority);
                    }
                if(status==ChunkStatus.FEATURES||status==ChunkStatus.INITIALIZE_LIGHT){
                    boolean features=status==ChunkStatus.FEATURES;int radius=features?2:1;
                    for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
                        int x=nx+dx,z=nz+dz;
                        if(dx==0&&dz==0||features&&OrderTestRules.rank(x,z,OrderTestRules.version(key.level))>=OrderTestRules.rank(nx,nz,OrderTestRules.version(key.level)))continue;
                        expansion.admit(x,z,ChunkStatus.FEATURES.getIndex(),priority);
                    }
                }
            }
            remaining-=expansion.count-beforeCount;
        }
        var result=new HashMap<Node,Integer>();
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
    private static final class Expansion {
        final Long2IntOpenHashMap[] visited=new Long2IntOpenHashMap[ChunkStatus.getStatusList().size()];
        final LongArrayList positions=new LongArrayList();
        final IntArrayList stages=new IntArrayList();
        int count,limit;
        Expansion(){for(int i=0;i<visited.length;i++){visited[i]=new Long2IntOpenHashMap();visited[i].defaultReturnValue(Integer.MAX_VALUE);}}
        void admit(int x,int z,int stage,int priority){
            if(stage==0)return;long position=ChunkPos.pack(x,z);var seen=visited[stage];
            int previous=seen.get(position);
            if(previous<=priority||previous==Integer.MAX_VALUE&&count>=limit)return;
            if(previous==Integer.MAX_VALUE)count++;
            seen.put(position,priority);positions.add(position);stages.add(stage);
        }
    }
}
