package com.abto.gametest;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.ChunkSnapshots;
import com.abto.minecraft.WorldgenRules;
import com.abto.minecraft.mixin.GenerationRequests;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Optional GameTest benchmark. Warm native CARVERS terrain, identical finite
 * feature rules, bounded rolling requests. This is not a client/login benchmark.
 * Retained output below is a test oracle, never a runtime history cache.
 */
final class NativeFeatureViewBenchmark {
    private static final int WINDOW=16;
    private record Done(ChunkPos pos,ChunkSnapshots.Installable value,Throwable error) {}
    static void runCold(ServerLevel level){
        if(!level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD))throw new AssertionError("cold view requires overworld");
        NativeFeatureTiming.enable();
        String originalFullScan=System.getProperty("abto.featureFullDiffScan");
        String originalMapReads=System.getProperty("abto.featureMapReads");
        boolean reserve=Boolean.parseBoolean(System.getProperty("abto.featureSourceReservations","true"));
        int tile=Integer.getInteger("abto.featureColdTileSize",0);
        if(tile!=0&&tile!=4&&tile!=8&&tile!=16)throw new IllegalArgumentException("cold tile size must be 0, 4, 8 or 16");
        try{
            var small=coldRoots(8,196608);assertCold(level,small);
            System.out.println("ABTO_FEATURE_COLD_PHASE name=fresh_8x8 includes_native_base=true");
            measure(level,small,true,true,true,1,reserve);
            var rowRoots=coldRoots(32,196864);var roots=tile==0?rowRoots:tiledRoots(32,196864,tile);assertCold(level,roots);
            if(roots.size()!=rowRoots.size()||!new HashSet<>(roots).equals(new HashSet<>(rowRoots)))throw new AssertionError("tiled order changed target set");
            System.out.println("ABTO_FEATURE_COLD_PHASE name=fresh_32x32 includes_native_base=true tile_size="+tile+" full_diff_scan="+Boolean.getBoolean("abto.featureFullDiffScan"));
            var reference=measure(level,roots,true,true,true,2,reserve);
            // measure() has drained and closed every worker before this switch.
            // Revisit uses the opposite scan, with an independent field oracle.
            System.setProperty("abto.featureFullDiffScan",Boolean.toString(!Boolean.getBoolean("abto.featureFullDiffScan")));
            System.setProperty("abto.featureMapReads",Boolean.toString(!Boolean.getBoolean("abto.featureMapReads")));
            System.out.println("ABTO_FEATURE_COLD_PHASE name=revisit_32x32_reverse native_residency_allowed=true abto_history=false");
            var repeated=measure(level,rowRoots.reversed(),true,true,true,3,!reserve);
            for(var p:roots){
                var report=DeterminismAuditTest.compare(reference.get(p).snapshot(),repeated.get(p).snapshot(),level.registryAccess(),level.getMinY()>>4,level.getHeight()>>4);
                if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("cold/reverse revisit fields differ "+p+" "+report);
            }
            System.out.println("ABTO_FEATURE_COLD_PASS dimension=minecraft:overworld fresh_roots=1088 revisit_roots=1024 field_comparisons=1024 cross_reservation_modes=true cross_diff_scan_modes=true cross_lookup_modes=true prewarm=false prototype_only=true no_history=true remaining_owned_tickets=0");
        }finally{
            if(originalFullScan==null)System.clearProperty("abto.featureFullDiffScan");else System.setProperty("abto.featureFullDiffScan",originalFullScan);
            if(originalMapReads==null)System.clearProperty("abto.featureMapReads");else System.setProperty("abto.featureMapReads",originalMapReads);
            NativeFeatureTiming.enabled=false;
        }
    }
    private static List<ChunkPos> coldRoots(int side,int origin){
        var roots=new ArrayList<ChunkPos>();for(int z=0;z<side;z++)for(int i=0;i<side;i++)roots.add(new ChunkPos(origin+((z&1)==0?i:side-1-i),origin+z));return roots;
    }
    // Equal-priority test requests only. No larger window or result retention;
    // isolate locality of admission from the source-lifetime optimization.
    private static List<ChunkPos> tiledRoots(int side,int origin,int tile){
        var roots=new ArrayList<ChunkPos>();
        for(int tz=0;tz<side/tile;tz++)for(int txi=0;txi<side/tile;txi++){
            int tx=(tz&1)==0?txi:side/tile-1-txi;
            for(int z=0;z<tile;z++)for(int i=0;i<tile;i++)roots.add(new ChunkPos(origin+tx*tile+((z&1)==0?i:tile-1-i),origin+tz*tile+z));
        }
        return roots;
    }
    private static void assertCold(ServerLevel level,List<ChunkPos> roots){
        onOwner(level,()->{var access=(GenerationRequests)level.getChunkSource();for(var p:roots)for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++)if(access.abto$visible(ChunkPos.pack(p.x()+dx,p.z()+dz))!=null)throw new AssertionError("cold native base already visible");});
    }
    static void run(ServerLevel level) {
        var roots=new ArrayList<ChunkPos>();var basePositions=new LinkedHashSet<ChunkPos>();
        for(int z=0;z<8;z++)for(int i=0;i<8;i++){
            int x=(z&1)==0?i:7-i;var p=new ChunkPos(32768+x,32768+z);roots.add(p);
            for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++)basePositions.add(new ChunkPos(p.x()+dx,p.z()+dz));
        }
        var ticket=new Ticket(WorldgenRules.residencyTicket(),ChunkLevel.byStatus(ChunkStatus.CARVERS));
        var held=new ArrayList<ChunkPos>();var preload=new NativeFeatureBases(level,256);
        NativeFeatureTiming.enable();
        try {
            long start=System.nanoTime(),cpu=processCpu();
            var lease=await(preload.acquire(basePositions));await(lease.ready());
            onOwner(level,()->{
                var storage=((GenerationRequests)level.getChunkSource()).abto$tickets();
                for(var p:basePositions)if(storage.getTickets(p.pack()).stream().anyMatch(t->t.getType()==ticket.getType()&&t.getTicketLevel()==ticket.getTicketLevel()))throw new AssertionError("benchmark ticket conflict");
                for(var p:basePositions){level.getChunkSource().addTicket(ticket,p);held.add(p);}
            });
            await(lease.release());await(lease.released());await(preload.close());
            System.out.printf(Locale.ROOT,"ABTO_FEATURE_VIEW_PREWARM roots=64 bases=256 wall_ms=%.3f process_cpu_ms=%.3f measured_rows_exclude_native_noise=true%n",ms(System.nanoTime()-start),ms(processCpu()-cpu));
            Map<ChunkPos,ChunkSnapshots.Installable> reference=null;
            // ABBA avoids attributing a monotonic warm-up trend to sharing.
            boolean footprint=Boolean.getBoolean("abto.featureFootprintBenchmark");
            boolean basePriority=Boolean.getBoolean("abto.featureBasePriorityBenchmark");
            boolean[] modes={false,true,true,false};long fields=0;
            for(int pass=0;pass<modes.length;pass++){
                var result=measure(level,roots,basePriority||footprint||modes[pass],basePriority||footprint&&modes[pass],!basePriority||modes[pass],pass+1);
                if(reference==null)reference=result;
                else for(var p:roots){
                    var report=DeterminismAuditTest.compare(reference.get(p).snapshot(),result.get(p).snapshot(),level.registryAccess(),level.getMinY()>>4,level.getHeight()>>4);
                    if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("view benchmark field mismatch "+p+" "+report);
                    fields++;
                }
            }
            System.out.println("ABTO_FEATURE_VIEW_PASS roots=64 passes=4 field_comparisons="+fields+" window=16 source_workers=2 generation_workers=2 codec_workers=2 prototype_only=true no_history=true remaining_owned_tickets=0");
        } finally {
            await(preload.close());
            onOwner(level,()->{var storage=((GenerationRequests)level.getChunkSource()).abto$tickets();for(var p:held)storage.removeTicket(ticket,p);});
            NativeFeatureTiming.enabled=false;
        }
    }
    private static Map<ChunkPos,ChunkSnapshots.Installable> measure(ServerLevel level,List<ChunkPos> roots,boolean shared,boolean compact,boolean basePriority,int pass){
        return measure(level,roots,shared,compact,basePriority,pass,true);
    }
    private static Map<ChunkPos,ChunkSnapshots.Installable> measure(ServerLevel level,List<ChunkPos> roots,boolean shared,boolean compact,boolean basePriority,int pass,boolean reserve){
        var bases=new NativeFeatureBases(level,256,basePriority);
        var active=new HashMap<ChunkPos,NativeFeatureTargets.Request>();
        String admissionMode=pass==2&&roots.size()==1024?System.getProperty("abto.featurePriorityAdmission","none"):"none";
        if(!Set.of("none","fifo","locality").contains(admissionMode))throw new IllegalArgumentException("priority admission mode");
        int requestWindow=pass==2&&roots.size()==1024?Integer.getInteger("abto.featureRequestWindow",WINDOW):WINDOW;
        if(requestWindow<1||requestWindow>64||requestWindow>WINDOW&&admissionMode.equals("none"))throw new IllegalArgumentException("larger experimental window requires capacity-aware admission; maximum 64");
        // Admission can overlap more wanted targets without adding worker slots
        // or increasing the base/source/merge spatial capacities.
        var admission=admissionMode.equals("none")?null:new NativeFeatureAdmission(requestWindow,roots.size(),compact?1:2,admissionMode.equals("locality"));
        int cx=(int)roots.stream().mapToInt(ChunkPos::x).average().orElseThrow()+1,cz=(int)roots.stream().mapToInt(ChunkPos::z).average().orElseThrow()+1;
        int[] focus={cx,cz};java.util.function.ToIntFunction<ChunkPos> score=p->Math.max(Math.abs(p.x()-focus[0]),Math.abs(p.z()-focus[1]));
        var waiting=new HashSet<>(roots);var near=new HashSet<ChunkPos>();for(var p:roots)if(score.applyAsInt(p)<=3)near.add(p);
        if(admission!=null)for(var p:roots)admission.offer(p,score.applyAsInt(p));
        try(var profile=NativeFeatureProfile.start(pass);
            var generation=new RegionExecutor(2,"abto-view-merge-light");
            var codec=new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(32));
            var scheduler=new RegionExecutor(2,"abto-view-sources");
            var sources=new NativeFeatureSources(bases.context(),level.getSeed(),196,scheduler,compact);
            var decorations=new NativeFeatureDecorations(bases.context(),sources,100,generation)){
            var pipeline=new NativeFeaturePipeline(bases,sources,shared?decorations:null,NativeFeatureWorkExecutor.of(generation),codec,reserve);
            try(var targets=new NativeFeatureTargets(requestWindow,pipeline)){
                var queue=new LinkedBlockingQueue<Done>();var results=new LinkedHashMap<ChunkPos,ChunkSnapshots.Installable>();
                var first=new AtomicLong();long start=System.nanoTime(),cpu=processCpu();int admitted=0,peakBases=0,peakSources=0,peakDecorations=0,priorityUpdates=0;long admissionNanos=0,nearNanos=0;
                try{
                    while(results.size()<roots.size()){
                        while(active.size()<requestWindow&&admitted<roots.size()){
                            long pickStart=System.nanoTime();var p=admission==null?roots.get(admitted):admission.poll();admissionNanos+=System.nanoTime()-pickStart;
                            if(p==null)break;
                            if(admission!=null){int lowest=waiting.stream().mapToInt(score).min().orElseThrow();if(score.applyAsInt(p)!=lowest)throw new AssertionError("locality bypassed nearer pending target");}
                            waiting.remove(p);admitted++;
                            var request=targets.request(p,admission==null?0:score.applyAsInt(p));active.put(p,request);
                            request.result().whenComplete((value,error)->{
                                if(error==null)first.compareAndSet(0,System.nanoTime()-start);
                                request.released().whenComplete((v,releaseError)->queue.add(new Done(p,value,error!=null?error:releaseError)));
                            });
                        }
                        if(active.isEmpty())throw new AssertionError("admission stalled with no active work");
                        peakBases=Math.max(peakBases,bases.liveEntries());peakSources=Math.max(peakSources,sources.liveEntries());peakDecorations=Math.max(peakDecorations,decorations.liveEntries());
                        Done done;try{done=queue.poll(60,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}
                        if(done==null)throw new AssertionError("view result timeout");
                        if(done.error()!=null)throw new AssertionError("view request failed "+done.pos(),done.error());
                        active.remove(done.pos()).close();results.put(done.pos(),done.value());
                        if(admission!=null)admission.drained(done.pos());
                        if(near.remove(done.pos())&&near.isEmpty())nearNanos=System.nanoTime()-start;
                        if(admission!=null&&results.size()==128){
                            focus[0]+=4;focus[1]-=4;admission.reprioritize(score);
                            for(var entry:active.entrySet()){entry.getValue().priority(score.applyAsInt(entry.getKey()));priorityUpdates++;}
                        }
                    }
                    long wall=System.nanoTime()-start,process=processCpu()-cpu;
                    if(admission!=null&&(admission.active()!=0||admission.pending()!=0||admission.held(0)!=0||admission.held(1)!=0||admission.held(2)!=0))throw new AssertionError("admission ownership leaked");
                    if(targets.liveEntries()!=0||bases.liveEntries()!=0||bases.tickets()!=0||sources.liveEntries()!=0||decorations.liveEntries()!=0)throw new AssertionError("view dependency leak");
                    long merges=shared?decorations.mergeBodies():pipeline.mergeBodies(),mergeCpu=shared?decorations.cpuNanos():pipeline.mergeCpu();
                    System.out.println("ABTO_FEATURE_LOOKUP_MODE pass="+pass+" indexed="+!Boolean.getBoolean("abto.featureMapReads")+" request_window="+requestWindow);
                    System.out.printf(Locale.ROOT,"ABTO_FEATURE_VIEW_ROW pass=%d admission=%s admission_wall_ms=%.3f near_7x7_ms=%.3f active_priority_updates=%d shared=%s compact=%s base_priority=%s source_reservations=%s priority_publications=%d roots=%d first_ms=%.3f wall_ms=%.3f process_cpu_ms=%.3f source_cpu_ms=%.3f merge_cpu_ms=%.3f light_capture_cpu_ms=%.3f encode_cpu_ms=%.3f base_copy_wall_ms=%.3f base_copies=%d source_bodies=%d merge_bodies=%d sampled_peak_bases=%d sampled_peak_sources=%d sampled_peak_decorations=%d%n",pass,admissionMode,ms(admissionNanos),ms(nearNanos),priorityUpdates,shared,compact,basePriority,reserve,bases.priorityPublications(),roots.size(),ms(first.get()),ms(wall),ms(process),ms(sources.cpuNanos()),ms(mergeCpu),ms(pipeline.lightCpu()),ms(pipeline.encodeCpu()),ms(bases.copyNanos()),bases.copies(),sources.sourceBodies(),merges,peakBases,peakSources,peakDecorations);
                    return Map.copyOf(results);
                }finally{
                    for(var request:active.values())request.close();targets.close();await(targets.drained());
                    decorations.close();await(decorations.drained());sources.close();await(sources.drained());await(bases.close());
                }
            }
        }finally{await(bases.close());}
    }
    private static long processCpu(){return ((com.sun.management.OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean()).getProcessCpuTime();}
    private static double ms(long nanos){return nanos/1e6;}
    private static <T>T await(CompletableFuture<T> future){try{return future.get(60,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("view benchmark future",e);}}
    private static void onOwner(ServerLevel level,Runnable action){await(new NativeFeatureOwner(level.getServer()).call(()->{action.run();return null;}));}
}
