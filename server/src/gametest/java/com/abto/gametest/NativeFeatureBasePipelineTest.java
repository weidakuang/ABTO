package com.abto.gametest;

import com.abto.core.RegionExecutor;
import com.abto.core.Snapshot;
import com.abto.minecraft.WorldgenRules;
import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Native asynchronous CARVERS -> overlapping immutable features -> light ->
 * installation encoding. Runs in a separate coordinator, never blocks the owner.
 */
final class NativeFeatureBasePipelineTest {
    static void run(ServerLevel level,ChunkPos decoratedFixture){
        var roots=List.of(new ChunkPos(8191,8192),new ChunkPos(8192,8192),new ChunkPos(8193,8192));
        var all=new HashSet<ChunkPos>();roots.forEach(p->all.addAll(positions(p)));var results=new LinkedHashMap<ChunkPos,Snapshot>();
        await(owner(level,()->{
            for(var pos:all)if(((GenerationRequests)level.getChunkSource()).abto$visible(pos.pack())!=null)throw new AssertionError("cold base target already loaded");return null;
        }));
        var bases=new NativeFeatureBases(level,90);long start=System.nanoTime();long firstBase=0,firstOutput=0,checks=0;
        var foreign=new Ticket(WorldgenRules.residencyTicket(),ChunkLevel.byStatus(ChunkStatus.CARVERS));
        try(var gen=new ThreadPoolExecutor(4,4,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(128));var codec=new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(16));var sourcesExecutor=new RegionExecutor(4,"abto-native-base-sources");
            var sources=new NativeFeatureSources(bases.context(),level.getSeed(),56,sourcesExecutor);
            var merges=new NativeFeatureDecorations(bases.context(),sources,12,sourcesExecutor)){
            var a=await(bases.acquire(positions(roots.get(0))));var b=await(bases.acquire(positions(roots.get(1))));
            try{
                failed(bases.acquire(positions(roots.get(2))));
                if(bases.requests()!=90||bases.liveEntries()!=90)throw new AssertionError("base capacity mutated partial request");
                var baseA=await(a.ready());firstBase=System.nanoTime()-start;
                var baseB=await(b.ready());
                if(baseA.context()!=baseB.context()||baseA==baseB)throw new AssertionError("base scope identity or per-request bounds");
                for(var pos:positions(roots.get(0)))if(baseB.chunks().containsKey(pos.pack())&&baseA.sections(pos.x(),pos.z())!=baseB.sections(pos.x(),pos.z()))throw new AssertionError("overlapping base copied twice");
                var other=new NativeFeatureBases(level,81);
                try{failed(other.acquire(positions(roots.getFirst())));if(other.requests()!=0||other.tickets()!=0)throw new AssertionError("ticket conflict admitted work");}
                finally{await(other.close());}
                await(owner(level,()->{level.getChunkSource().addTicket(foreign,roots.getFirst());return null;}));
                var encA=new LinkedBlockingQueue<Runnable>();var encB=new LinkedBlockingQueue<Runnable>();var encC=new LinkedBlockingQueue<Runnable>();
                try(var wa=new NativeFeatureWave(baseA,List.of(roots.get(0)),49,gen,encA::add,sources,merges,20);
                    var wb=new NativeFeatureWave(baseB,List.of(roots.get(1)),49,gen,encB::add,sources,merges,10)){
                    var finishA=take(encA);var finishB=take(encB);finishA.run();
                    if(merges.mergeBodies()!=12)throw new AssertionError("overlapping decorations repeated");
                    results.put(roots.get(0),await(wa.result(roots.get(0))).snapshot());await(wa.released());firstOutput=System.nanoTime()-start;
                    checks+=auditAuthority(level,baseA);await(a.release());
                    if(bases.liveEntries()!=81||bases.tickets()!=81)throw new AssertionError("first base fringe retained");
                    var c=await(bases.acquire(positions(roots.get(2))));
                    try{
                        var baseC=await(c.ready());
                        try(var wc=new NativeFeatureWave(baseC,List.of(roots.get(2)),49,gen,encC::add,sources,merges,0)){
                            var finishC=take(encC);finishB.run();
                            results.put(roots.get(1),await(wb.result(roots.get(1))).snapshot());await(wb.released());
                            checks+=auditAuthority(level,baseB);await(b.release());
                            if(bases.liveEntries()!=81||bases.tickets()!=81)throw new AssertionError("second base fringe retained");
                            finishC.run();results.put(roots.get(2),await(wc.result(roots.get(2))).snapshot());await(wc.released());
                            checks+=auditAuthority(level,baseC);
                        }
                    }finally{await(c.release());}
                }
                if(bases.requests()!=99||bases.copies()!=99||bases.liveEntries()!=0||bases.tickets()!=0||sources.sourceBodies()!=63||sources.liveEntries()!=0)throw new AssertionError("native rolling work/retirement "+bases.requests()+"/"+bases.copies()+"/"+sources.sourceBodies());
                if(merges.mergeBodies()!=15||merges.liveEntries()!=0)throw new AssertionError("rolling decoration work/retirement");
                await(bases.close());
                // Explicit reference execution after the cold rolling run. The
                // world's native base may now be warm; compare fields/work counts,
                // never use this second phase as a cold speed baseline.
                int referenceRequests=0,referenceCopies=0,referenceSources=0;
                for(var root:roots){
                    var reference=new NativeFeatureBases(level,81);var lease=await(reference.acquire(positions(root)));
                    try{
                        var base=await(lease.ready());
                        try(var wave=new NativeFeatureWave(base,level.getSeed(),List.of(root),49,gen,codec)){
                            var expected=await(wave.result(root)).snapshot();await(wave.released());referenceSources+=wave.sourceBodies();
                            var report=DeterminismAuditTest.compare(expected,results.get(root),base.registries(),base.minY()>>4,base.height()>>4);
                            if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("native rolling output differs: "+report);
                        }
                    }finally{await(lease.release());await(reference.close());}
                    referenceRequests+=reference.requests();referenceCopies+=reference.copies();
                }
                if(referenceRequests!=243||referenceCopies!=243||referenceSources!=147)throw new AssertionError("reference work count");
                await(owner(level,()->{
                    var storage=((GenerationRequests)level.getChunkSource()).abto$tickets();
                    for(var pos:all)if(storage.getTickets(pos.pack()).stream().anyMatch(t->t.getType()==TestRegistration.baseTicket()))throw new AssertionError("native ticket leaked");
                    if(storage.getTickets(roots.getFirst().pack()).stream().noneMatch(t->t.getType()==foreign.getType()&&t.getTicketLevel()==foreign.getTicketLevel()))throw new AssertionError("foreign ticket removed");return null;
                }));
                System.out.println("ABTO_NATIVE_FEATURE_BASE_PIPELINE_PASS roots=3 distinct_base_requests=99 frozen_copies=99 independent_requests=243 independent_copies=243 rolling_sources=63 independent_sources=147 field_comparisons=3 authority_block_checks="+checks+" authority_biome_checks="+(checks/64)+" tickets_remaining=0 foreign_ticket_preserved=true first_base_ms="+firstBase/1e6+" first_encoded_ms="+firstOutput/1e6+" owner_copy_total_ms="+bases.copyNanos()/1e6+" owner_copy_max_ms="+bases.maxCopyNanos()/1e6+" timings_not_vanilla_speed_comparison=true");
                System.out.println("ABTO_NATIVE_DECORATION_ROLLING_PASS targets=3 independent_merges=27 shared_merges=15 capacity=12 field_comparisons=3 remaining_decorations=0");
            }finally{await(a.release());await(b.release());}
        }finally{await(bases.close());await(owner(level,()->{((GenerationRequests)level.getChunkSource()).abto$tickets().removeTicket(foreign,roots.getFirst());return null;}));}
        cancellation(level,decoratedFixture);
    }
    private static void cancellation(ServerLevel level,ChunkPos decoratedFixture){
        var nativeResult=new CompletableFuture<ChunkResult<net.minecraft.world.level.chunk.ChunkAccess>>();
        var scope=new NativeFeatureBases(level,1,p->nativeResult);var pos=new ChunkPos(16384,16384);
        var lease=await(scope.acquire(List.of(pos)));var output=lease.ready();output.cancel(false);
        if(lease.ready().isDone())throw new AssertionError("cancelled view poisoned base result");
        await(lease.release());var closing=scope.close();
        await(owner(level,()->{if(scope.tickets()!=1||scope.liveEntries()!=1||closing.isDone())throw new AssertionError("in-flight generation ticket released early");return null;}));
        nativeResult.completeExceptionally(new IllegalStateException("injected native request failure"));await(closing);
        if(scope.tickets()!=0||scope.liveEntries()!=0||scope.copies()!=0)throw new AssertionError("cancelled native base retained/copied");
        failed(scope.acquire(List.of(pos)));
        await(owner(level,()->{if(((GenerationRequests)level.getChunkSource()).abto$tickets().getTickets(pos.pack()).stream().anyMatch(t->t.getType()==TestRegistration.baseTicket()))throw new AssertionError("cancelled base native ticket leaked");return null;}));
        // Existing decorated chunks are never used as an allegedly pristine
        // baseline, even when the native CARVERS future already holds an imposter.
        var decorated=new NativeFeatureBases(level,1);var old=await(decorated.acquire(List.of(decoratedFixture)));
        try{failedBecause(old.ready(),"base is missing or already decorated");if(decorated.copies()!=0)throw new AssertionError("decorated base copied");}
        finally{await(old.release());await(decorated.close());}
        if(decorated.tickets()!=0||decorated.liveEntries()!=0)throw new AssertionError("decorated rejection leaked");
        // A synchronous request exception must release an already acquired
        // ticket as well as the ordinary asynchronous failure path above.
        var throwing=new NativeFeatureBases(level,1,p->{throw new IllegalStateException("injected request dispatch failure");});
        var bad=await(throwing.acquire(List.of(pos)));
        try{failedBecause(bad.ready(),"injected request dispatch failure");}
        finally{await(bad.release());await(throwing.close());}
        if(throwing.tickets()!=0||throwing.liveEntries()!=0||throwing.copies()!=0)throw new AssertionError("dispatch failure leaked");
        System.out.println("ABTO_NATIVE_FEATURE_BASE_LIFETIME_PASS native_completion_gate=true cancel_view_isolated=true close_rejects_requests=true cancelled_copy_skipped=true native_tickets_cleared=true owner_responsive=true decorated_base_rejected=true dispatch_failure_cleared=true");
    }
    private static List<ChunkPos> positions(ChunkPos root){var out=new ArrayList<ChunkPos>();for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)out.add(new ChunkPos(root.x()+x,root.z()+z));return out;}
    private static long auditAuthority(ServerLevel level,NativeFeaturesPrototype.Base base){
        return await(owner(level,()->{
            long checks=0;var access=(GenerationRequests)level.getChunkSource();
            for(var item:base.chunks().entrySet()){
                var holder=access.abto$visible(item.getKey());var chunk=holder==null?null:holder.getChunkIfPresentUnchecked(ChunkStatus.CARVERS);
                if(chunk==null||chunk.getPersistedStatus()!=ChunkStatus.CARVERS)throw new AssertionError("authority base advanced or unloaded while leased");
                var expected=item.getValue();var actual=chunk.getSections();
                for(int s=0;s<expected.length;s++)for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                    if(expected[s].getBlockState(x,y,z)!=actual[s].getBlockState(x,y,z))throw new AssertionError("authority base mutated");checks++;
                }
                for(int s=0;s<expected.length;s++)for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++){
                    if(!expected[s].getNoiseBiome(x,y,z).unwrapKey().equals(actual[s].getNoiseBiome(x,y,z).unwrapKey()))throw new AssertionError("authority base biome changed");
                }
            }
            return checks;
        }));
    }
    private static <T>CompletableFuture<T> owner(ServerLevel level,java.util.function.Supplier<T> action){var f=new CompletableFuture<T>();level.getServer().execute(()->{try{f.complete(action.get());}catch(Throwable error){f.completeExceptionally(error);}});return f;}
    private static <T>T await(CompletableFuture<T> future){try{return future.get(90,TimeUnit.SECONDS);}catch(Exception error){throw new AssertionError("native base pipeline",error);}}
    private static void failedBecause(CompletableFuture<?> future,String message){
        try{future.get(30,TimeUnit.SECONDS);throw new AssertionError("failure swallowed");}
        catch(ExecutionException e){for(Throwable t=e;t!=null;t=t.getCause())if(t instanceof IllegalStateException&&message.equals(t.getMessage()))return;throw new AssertionError("wrong failure",e);}
        catch(Exception e){throw new AssertionError("failure did not settle",e);}
    }
    private static void failed(CompletableFuture<?> future){try{future.get(30,TimeUnit.SECONDS);throw new AssertionError("failure swallowed");}catch(ExecutionException|CancellationException expected){}catch(Exception error){throw new AssertionError(error);}}
    private static Runnable take(BlockingQueue<Runnable> queue){try{var r=queue.poll(30,TimeUnit.SECONDS);if(r==null)throw new AssertionError("encoding not queued");return r;}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}}
}
