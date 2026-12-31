package com.abto.gametest;

import com.abto.minecraft.WorldgenPriorities;
import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkPyramid;

/** Real native dependency layout, with no world tickets requested by priority calculation. */
public final class WorldgenPriorityTest {
    public static CompletableFuture<Void> run(ServerLevel level){
        GenerationOrderTopologyTest.run();
        exhaustiveClosure(level);
        PriorityPlanBenchmark.run(level);
        var owner=level.getServer();var first=new Object();var second=new Object();
        long position=ChunkPos.pack(2000,2000);var access=(GenerationRequests)level.getChunkSource();
        if(access.abto$visible(position)!=null)throw new AssertionError("priority fixture unexpectedly loaded");
        WorldgenPriorities.update(first,level,List.of(position),2000,2000,false);
        WorldgenPriorities.update(second,level,List.of(position),2008,2000,false);
        var result=waitFor(()->WorldgenPriorities.priority(level,2002,2000,ChunkStatus.FEATURES)==-128
            &&WorldgenPriorities.priority(level,2002,2000,ChunkStatus.NOISE)==-128)
            .thenComposeAsync(v->{
                if(access.abto$visible(position)!=null)throw new AssertionError("priority created a generation ticket");
                WorldgenPriorities.remove(first);
                return waitFor(()->WorldgenPriorities.priority(level,2002,2000,ChunkStatus.NOISE)==-56);
            },owner).thenComposeAsync(v->{
                WorldgenPriorities.update(second,level,List.of(ChunkPos.pack(-2000,-2000)),-2000,-2000,false);
                return waitFor(()->WorldgenPriorities.priority(level,2000,2000,ChunkStatus.INITIALIZE_LIGHT)==Integer.MAX_VALUE
                    &&WorldgenPriorities.priority(level,-2000,-2000,ChunkStatus.INITIALIZE_LIGHT)==-128);
            },owner).thenRunAsync(()->{
                WorldgenPriorities.remove(second);
                if(WorldgenPriorities.priority(level,-2000,-2000,ChunkStatus.INITIALIZE_LIGHT)!=Integer.MAX_VALUE)
                    throw new AssertionError("cancelled world priority retained");
                if(access.abto$visible(position)!=null)throw new AssertionError("priority-only computation loaded a chunk");
                System.out.println("ABTO_PRIORITY_INHERITANCE_PASS ordered_and_native=true shared=true move=true cancel=true no_tickets=true");
            },owner);
        return result.whenComplete((v,error)->{WorldgenPriorities.remove(first);WorldgenPriorities.remove(second);})
            .thenComposeAsync(v->sendReadiness(level),owner);
    }
    private static CompletableFuture<Void> sendReadiness(ServerLevel level){
        var owner=level.getServer();var first=new Object();var second=new Object();
        var access=(GenerationRequests)level.getChunkSource();
        for(int x=3999;x<=4003;x++)for(int z=3999;z<=4001;z++)
            if(access.abto$visible(ChunkPos.pack(x,z))!=null)throw new AssertionError("send readiness fixture loaded");
        WorldgenPriorities.updateReadyToSend(first,level,List.of(ChunkPos.pack(4000,4000)),4000,4000);
        WorldgenPriorities.updateReadyToSend(second,level,List.of(ChunkPos.pack(4002,4000)),4010,4000);
        return waitFor(()->fullRing(level,4000,4000,-128)
            &&WorldgenPriorities.priority(level,4003,4000,ChunkStatus.FULL)==-56)
            .thenComposeAsync(v->{
                // FULL in the shared neighbor is required by native postprocessing,
                // not merely its FEATURES or LIGHT stage. Removing one recipient
                // must restore the other recipient's priority instead of deleting it.
                WorldgenPriorities.remove(first);
                return waitFor(()->fullRing(level,4002,4000,-56)
                    &&WorldgenPriorities.priority(level,4000,4000,ChunkStatus.FULL)==Integer.MAX_VALUE);
            },owner).thenComposeAsync(v->{
                WorldgenPriorities.updateReadyToSend(second,level,List.of(ChunkPos.pack(-4000,-4000)),-4000,-4000);
                return waitFor(()->fullRing(level,-4000,-4000,-128)
                    &&WorldgenPriorities.priority(level,4002,4000,ChunkStatus.FULL)==Integer.MAX_VALUE);
            },owner).thenRunAsync(()->{
                WorldgenPriorities.remove(second);
                if(!fullRing(level,-4000,-4000,Integer.MAX_VALUE))throw new AssertionError("send readiness priority retained after cancel");
                for(int x=3999;x<=4003;x++)for(int z=3999;z<=4001;z++)
                    if(access.abto$visible(ChunkPos.pack(x,z))!=null)throw new AssertionError("send readiness priority requested terrain");
                System.out.println("ABTO_SEND_READINESS_PRIORITY_PASS full_neighbors=9 shared=true move=true cancel=true no_tickets=true");
            },owner).thenComposeAsync(v->{
                var positions=new ArrayList<Long>();
                for(int dx=-8;dx<8;dx++)for(int dz=-8;dz<8;dz++)positions.add(ChunkPos.pack(8000+dx,8000+dz));
                WorldgenPriorities.updateReadyToSend(first,level,positions,8000,8000);
                return waitFor(()->{
                    // Independent minimum over each target's full-neighbor requirement.
                    // 256 requests need 324 FULL roots, without exceeding request capacity.
                    for(int x=7991;x<=8008;x++)for(int z=7991;z<=8008;z++){
                        int expected=Integer.MAX_VALUE;
                        for(long position:positions){int px=(int)position,pz=(int)(position>>32);
                            if(Math.abs(px-x)>1||Math.abs(pz-z)>1)continue;
                            int distance=Math.max(Math.abs(px-8000),Math.abs(pz-8000));
                            expected=Math.min(expected,distance<=3?-128+distance:-64+distance);
                        }
                        if(WorldgenPriorities.priority(level,x,z,ChunkStatus.FULL)!=expected)return false;
                    }
                    return true;
                });
            },owner).thenRunAsync(()->{
                WorldgenPriorities.remove(first);
                if(WorldgenPriorities.priority(level,8008,8008,ChunkStatus.FULL)!=Integer.MAX_VALUE
                    ||access.abto$visible(ChunkPos.pack(8000,8000))!=null)throw new AssertionError("full-view priority lifetime/ticket violation");
                System.out.println("ABTO_SEND_READINESS_VIEW_PASS requests=256 full_roots=324 original_request_limit=true no_tickets=true");
            },owner).whenComplete((v,error)->{WorldgenPriorities.remove(first);WorldgenPriorities.remove(second);});
    }
    private static boolean fullRing(ServerLevel level,int x,int z,int priority){
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)
            if(WorldgenPriorities.priority(level,x+dx,z+dz,ChunkStatus.FULL)!=priority)return false;
        return true;
    }
    private record Point(int x,int z,int stage){}
    /** Breadth-first object graph oracle, independent of the primitive DFS implementation. */
    private static void exhaustiveClosure(ServerLevel level){
        try {
            var node=Class.forName("com.abto.minecraft.WorldgenPriorities$Node");
            var ctor=node.getDeclaredConstructor(ServerLevel.class,int.class,int.class,int.class);ctor.setAccessible(true);
            var expand=WorldgenPriorities.class.getDeclaredMethod("expand",Map.class);expand.setAccessible(true);
            var x=node.getDeclaredMethod("x");x.setAccessible(true);
            var z=node.getDeclaredMethod("z");z.setAccessible(true);
            var stage=node.getDeclaredMethod("stage");stage.setAccessible(true);
            long checked=0;
            int side=OrderTestRules.version(level)==3?4:3, phases=side*side;
            for(int rank=0;rank<phases+6;rank++) {
                var roots=new LinkedHashMap<Point,Integer>();
                roots.put(new Point(-3000+rank/side,-3000+rank%side,ChunkStatus.FULL.getIndex()),-128);
                roots.put(new Point(-2997,-3001,ChunkStatus.INITIALIZE_LIGHT.getIndex()),-56);
                if(rank>=phases){
                    roots.clear();
                    if(rank==phases)for(int dx=-8;dx<8;dx++)for(int dz=-8;dz<8;dz++){
                        int distance=Math.max(Math.abs(dx),Math.abs(dz));
                        roots.put(new Point(-3000+dx,-3000+dz,ChunkStatus.FULL.getIndex()),distance<=3?-128+distance:-64+distance);
                    }
                    else if(rank<phases+5){
                        int coordinate=(rank&1)==0?Integer.MIN_VALUE:Integer.MAX_VALUE;
                        roots.put(new Point(coordinate,rank<phases+3?coordinate:0,ChunkStatus.FULL.getIndex()),-128);
                    }else for(var status:ChunkStatus.getStatusList())
                        roots.put(new Point(-2000+status.getIndex()%3,2000, status.getIndex()),-100+status.getIndex());
                }
                var actualInput=new HashMap<Object,Integer>();
                for(var root:roots.entrySet()) {var p=root.getKey();actualInput.put(ctor.newInstance(level,p.x,p.z,p.stage),root.getValue());}
                var expected=new HashMap<Point,Integer>();
                var queue=new ArrayDeque<Map.Entry<Point,Integer>>();queue.addAll(roots.entrySet());
                while(!queue.isEmpty()) {
                    var item=queue.removeFirst();var p=item.getKey();int priority=item.getValue();
                    if(p.stage==0||expected.getOrDefault(p,Integer.MAX_VALUE)<=priority)continue;
                    expected.put(p,priority);
                    var status=ChunkStatus.getStatusList().get(p.stage);
                    var dependencies=ChunkPyramid.GENERATION_PYRAMID.getStepTo(status).directDependencies();
                    for(int distance=0;distance<dependencies.size();distance++) {
                        int before=dependencies.get(distance).getIndex();
                        for(int dx=-distance;dx<=distance;dx++)for(int dz=-distance;dz<=distance;dz++)
                            if(Math.max(Math.abs(dx),Math.abs(dz))==distance)
                                queue.addLast(Map.entry(new Point(p.x+dx,p.z+dz,before),priority));
                    }
                    if(status==ChunkStatus.FEATURES||status==ChunkStatus.INITIALIZE_LIGHT) {
                        boolean features=status==ChunkStatus.FEATURES;int radius=features?2:1;
                        for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++) {
                            if(dx==0&&dz==0)continue;int nx=p.x+dx,nz=p.z+dz;
                            if(features&&OrderTestRules.rank(nx,nz,OrderTestRules.version(level))>=OrderTestRules.rank(p.x,p.z,OrderTestRules.version(level)))continue;
                            queue.addLast(Map.entry(new Point(nx,nz,ChunkStatus.FEATURES.getIndex()),priority));
                        }
                    }
                }
                var actual=new HashMap<Point,Integer>();
                for(var entry:((Map<?,?>)expand.invoke(null,actualInput)).entrySet()) {
                    var n=entry.getKey();actual.put(new Point((int)x.invoke(n),(int)z.invoke(n),(int)stage.invoke(n)),(Integer)entry.getValue());
                }
                if(!actual.equals(expected))throw new AssertionError("priority closure differs at rank "+rank+" actual="+actual.size()+" expected="+expected.size());
                checked+=expected.size();
            }
            System.out.println("ABTO_PRIORITY_PLAN_PASS cases="+(phases+6)+" full_view=256 integer_wrap=true all_stages=true checked="+checked);
            System.out.println("ABTO_PRIORITY_CLOSURE_PASS ranks="+phases+" mixed_priorities=true negative_coordinates=true checked="+checked);
        }catch(ReflectiveOperationException error){throw new RuntimeException("priority closure audit",error);}
    }
    private static CompletableFuture<Void> waitFor(BooleanSupplier ready){
        var result=new CompletableFuture<Void>();poll(ready,result,System.nanoTime()+TimeUnit.SECONDS.toNanos(10));return result;
    }
    private static void poll(BooleanSupplier ready,CompletableFuture<Void> result,long deadline){
        try{
            if(ready.getAsBoolean()){result.complete(null);return;}
            if(System.nanoTime()>deadline){result.completeExceptionally(new AssertionError("priority calculation timeout"));return;}
            CompletableFuture.delayedExecutor(10,TimeUnit.MILLISECONDS).execute(()->poll(ready,result,deadline));
        }catch(Throwable error){result.completeExceptionally(error);}
    }
}
