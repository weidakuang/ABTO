package com.abto.minecraft.generation;

import com.abto.core.*;
import com.abto.minecraft.*;
import com.abto.minecraft.mixin.CandidateChunkRequests;
import com.google.common.jimfs.*;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.storage.*;

/** Session-scoped RAM-only native worldgen. No host paths, player data or gameplay ticking. */
public final class MemoryGeneration implements AutoCloseable {
    private record Key(String dimension,int x,int z){}
    private final ScheduledThreadPoolExecutor owner=new ScheduledThreadPoolExecutor(1,r->{var t=new Thread(r,"abto-candidate-owner");t.setDaemon(true);t.setPriority(Thread.NORM_PRIORITY-1);return t;});
    private final ThreadPoolExecutor workers=WorkPools.pool("candidate",AbtoConfig.options().generationThreads(),32768);
    // At most one frozen copy per live request (the same 64-entry admission bound).
    // These workers never touch mutable native chunks or drive the private owner pump.
    private final ThreadPoolExecutor snapshotCodec=WorkPools.pool("candidate-codec",AbtoConfig.options().codecThreads(),Protocol.MAX_CANDIDATE_WINDOW);
    // Correctness passed, but two same-host controls regressed; keep opt-in until
    // allocation/copy work is reduced instead of merely moving it to more threads.
    private final boolean asynchronousSnapshots=Boolean.getBoolean("abto.experimentalCandidateCodec");
    private final ActiveBatch<Key,ChunkSnapshots.Installable> tasks;
    // Owned exclusively by the private owner. Native futures progress through its pump;
    // the owner itself remains available to admit another bounded batch.
    private final Set<CompletableFuture<Map<Key,ChunkSnapshots.Installable>>> batches=new HashSet<>();
    private int activeBatches;
    // Owner-only: do not retire while close() is still releasing gates/subscribers.
    private boolean retirementArmed;
    private CompletableFuture<Void> idle=CompletableFuture.completedFuture(null);
    private final java.util.concurrent.atomic.AtomicLong worldsOpened=new java.util.concurrent.atomic.AtomicLong();
    private CompletableFuture<Void> warmup;
    private CompletableFuture<Void> prewarmRegion;
    private String priorityDimension="";
    private List<Long> priorityPositions=List.of();
    private int priorityCenterX,priorityCenterZ;
    private final Executor clientOwner;
    private final CompletableFuture<Void> registryReady;
    private final CompletableFuture<Void> resourcesPrepared=new CompletableFuture<>();
    public CompletableFuture<Void> resourcesPrepared(){return resourcesPrepared.thenApply(v->v);}
    private final String descriptor;private final boolean resident,pristine;
    private final LinkedHashSet<Key> residentCenters=new LinkedHashSet<>();
    private final Set<Key> residentRoots=new HashSet<>();
    private final boolean incrementalResidency=Boolean.parseBoolean(System.getProperty("abto.experimentalIncrementalResidency","true"));
    private final ResidencyTracker<Key> residency;
    // Match the strict protocol's bounded live view. Evicting at 256 while 1873 native
    // chunks are still visible repeatedly regenerated the dependency halos of that view.
    // Native RAM only, capped and cleared on session shutdown; no snapshot/disk cache.
    private static final int MAX_RESIDENT_CENTERS=2048;
    // Coherent generation working set, not a history/result cache. Retiring individual
    // decorators can leave their writes in a neighbor and make later regeneration differ.
    // Rotate the entire private world between bounded batches; installed native client
    // chunks are unaffected. An in-flight batch may finish its finite dependency halo.
    private static final int MAX_DECORATED_CHUNKS=4096;
    private FileSystem memory;private MemoryServer server;private WorldStem stem;
    private PackRepository packs;private LevelStorageSource.LevelStorageAccess storage;
    private volatile boolean closed;
    private final java.util.concurrent.atomic.AtomicBoolean closeOnce=new java.util.concurrent.atomic.AtomicBoolean();
    private final CompletableFuture<Void> terminated=new CompletableFuture<>();
    public CompletableFuture<Void> terminated(){return terminated.thenApply(v->v);}
    public MemoryGeneration(String descriptor,Executor clientOwner){this(descriptor,clientOwner,false);}
    public MemoryGeneration(String descriptor,Executor clientOwner,boolean resident){this(descriptor,clientOwner,resident,false);}
    public MemoryGeneration(String descriptor,Executor clientOwner,boolean resident,boolean pristine){this(descriptor,clientOwner,resident,pristine,CompletableFuture.completedFuture(null));}
    public MemoryGeneration(String descriptor,Executor clientOwner,boolean resident,boolean pristine,CompletableFuture<Void> registryReady){
        this.registryReady=registryReady.thenApply(v->v);
        this.descriptor=descriptor;this.clientOwner=clientOwner;this.resident=resident;this.pristine=pristine;
        residency=new ResidencyTracker<>(MAX_RESIDENT_CENTERS,key->{
            int radius=pristine?0:1;var needed=new HashSet<Key>();
            for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++)needed.add(new Key(key.dimension,key.x+dx,key.z+dz));
            return needed;
        });
        tasks=pristine?ActiveBatch.streaming(Protocol.MAX_CANDIDATE_WINDOW,owner,this::generatePristine)
            :new ActiveBatch<>(Protocol.MAX_CANDIDATE_WINDOW,owner,this::generateBatch);
        // Cancelled subscribers can leave native stage continuations behind. They may still own
        // shared generation locks, so a resident context must keep its private queues progressing.
        owner.scheduleWithFixedDelay(()->{
            if(server!=null)try{server.pump();}
            catch(Exception error){com.mojang.logging.LogUtils.getLogger().error("ABTO private generation maintenance failed",error);close();}
        },1,1,TimeUnit.MILLISECONDS);
    }
    public void forget(String dimension,int x,int z){if(!resident||closed)return;try{owner.execute(()->{var key=new Key(dimension,x,z);if(incrementalResidency?residency.forget(key):residentCenters.remove(key))refreshResidency();});}catch(RejectedExecutionException error){if(!closed)throw error;}}
    /** Called with client demand; expansion happens on its own coalescing worker. */
    public void prioritize(String dimension,List<Long> positions,int centerX,int centerZ){
        if(closed)return;var copy=List.copyOf(positions);
        try{owner.execute(()->{
            if(closed)return;priorityDimension=dimension;priorityPositions=copy;priorityCenterX=centerX;priorityCenterZ=centerZ;refreshPriorities();
        });}catch(RejectedExecutionException error){if(!closed)throw error;}
    }
    private void refreshPriorities(){
        if(server==null||priorityDimension.isEmpty())return;
        var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(priorityDimension)));
        if(level==null){WorldgenPriorities.remove(this);return;}
        WorldgenPriorities.update(this,level,priorityPositions,priorityCenterX,priorityCenterZ,false);
    }
    public void clearResident(){if(!resident||closed)return;try{owner.execute(()->{if(incrementalResidency)residency.clear();else residentCenters.clear();refreshResidency();});}catch(RejectedExecutionException error){if(!closed)throw error;}}
    private void retain(List<Key> batch) {retain(batch,false);}
    private void retain(List<Key> batch,boolean prewarm) {
        if(incrementalResidency){for(var key:batch)if(prewarm||tasks.interested(key))residency.retain(key);refreshResidency();return;}
        for(var key:batch)if(prewarm||tasks.interested(key)){residentCenters.remove(key);residentCenters.add(key);}
        while(residentCenters.size()>MAX_RESIDENT_CENTERS)residentCenters.removeFirst();refreshResidency();
    }
    private void refreshResidency() {
        if(server==null)return;
        if(incrementalResidency){
            residency.drain((key,add)->{
                var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(key.dimension)));
                var ticket=new net.minecraft.server.level.Ticket(WorldgenRules.residencyTicket(),net.minecraft.server.level.ChunkLevel.byStatus(pristine?ChunkStatus.INITIALIZE_LIGHT:ChunkStatus.FULL));
                if(add)level.getChunkSource().addTicket(ticket,new ChunkPos(key.x,key.z));
                else ((com.abto.minecraft.mixin.GenerationRequests)level.getChunkSource()).abto$tickets().removeTicket(ticket,new ChunkPos(key.x,key.z));
            });
            // Keep native distance and unload maintenance at the same points.
            for(var level:server.getAllLevels())level.getChunkSource().tick(()->true,false);
            return;
        }
        var needed=new HashSet<Key>();
        for(var key:residentCenters) {
            int radius=pristine?0:1;
            for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++)needed.add(new Key(key.dimension,key.x+dx,key.z+dz));
        }
        for(var key:needed)if(residentRoots.add(key)) {
            var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(key.dimension)));
            level.getChunkSource().addTicket(new net.minecraft.server.level.Ticket(WorldgenRules.residencyTicket(),net.minecraft.server.level.ChunkLevel.byStatus(pristine?ChunkStatus.INITIALIZE_LIGHT:ChunkStatus.FULL)),new ChunkPos(key.x,key.z));
        }
        for(var key:List.copyOf(residentRoots))if(!needed.contains(key)) {
            var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(key.dimension)));
            ((com.abto.minecraft.mixin.GenerationRequests)level.getChunkSource()).abto$tickets().removeTicket(new net.minecraft.server.level.Ticket(WorldgenRules.residencyTicket(),net.minecraft.server.level.ChunkLevel.byStatus(pristine?ChunkStatus.INITIALIZE_LIGHT:ChunkStatus.FULL)),new ChunkPos(key.x,key.z));residentRoots.remove(key);
        }
        // Native distance/ticket/unload maintenance, explicitly without world or entity simulation.
        for(var level:server.getAllLevels())level.getChunkSource().tick(()->true,false);
    }
    public long worldsOpened(){return worldsOpened.get();}
    /** Load registries while native terrain is already streaming; never hold login for worldgen setup. */
    public synchronized CompletableFuture<Void> warmUp() {
        if(closed)return CompletableFuture.failedFuture(new CancellationException("session ended"));
        if(warmup==null)warmup=CompletableFuture.runAsync(()->{
            try{if(closed)throw new CancellationException("session ended");if(stem==null)loadResources();}
            catch(Exception e){throw new CompletionException(e);}
        },owner);
        return warmup.thenApply(v->v);
    }
    public CompletableFuture<Snapshot> generate(String dimension,int x,int z) {
        return request(dimension,x,z).result();
    }
    /** One bounded login hint per private world. Native RAM only: no snapshots,
     * proof credits or installation permissions. Play requests share the native
     * stage futures and encode only when an authenticated offer actually arrives.
     * Retirement still waits for every native continuation through batches.
     */
    public CompletableFuture<Void> prewarmRegion(String dimension,int x,int z,int radius) {
        return prewarmRegion(dimension,x,z,radius,false);
    }
    /** Finish the center before admitting the remaining bounded ring. Both phases
     * share the same native RAM world and hold retirement until their work drains. */
    public synchronized CompletableFuture<Void> prewarmRegion(String dimension,int x,int z,int radius,boolean centerFirst) {
        if(!resident||!pristine||radius<0||radius>3
            ||Math.abs((long)x)>1875000||Math.abs((long)z)>1875000)
            throw new IllegalArgumentException("invalid prewarm region");
        if(prewarmRegion!=null)throw new IllegalStateException("prewarm region already submitted");
        var batch=new ArrayList<Key>();
        for(int ring=0;ring<=radius;ring++)for(int dx=-ring;dx<=ring;dx++)for(int dz=-ring;dz<=ring;dz++)
            if(Math.max(Math.abs(dx),Math.abs(dz))==ring&&Math.abs((long)x+dx)<=1875000&&Math.abs((long)z+dz)<=1875000)
                batch.add(new Key(dimension,x+dx,z+dz));
        var result=new CompletableFuture<Map<Key,ChunkSnapshots.Installable>>();
        prewarmRegion=result.thenApply(v->null);
        long prewarmStarted=System.nanoTime();
        try{owner.execute(()->{
            batches.add(result); // The outer lifetime also covers the gap between phases.
            if(!centerFirst||batch.size()==1){startPristine(batch,(key,value)->{},result,true);return;}
            var center=new CompletableFuture<Map<Key,ChunkSnapshots.Installable>>();
            batches.add(center);
            center.whenComplete((value,error)->{
                if(error!=null){finishPristine(result,Map.of(),error);return;}
                Measurements.pipeline("prewarm_center_generated",prewarmStarted);
                // Completion runs on the private owner. startPristine checks close
                // before admitting the ring, including disconnect between phases.
                startPristine(batch.subList(1,batch.size()),(key,snapshot)->{},result,true);
            });
            startPristine(List.of(batch.getFirst()),(key,value)->{},center,true);
        });}
        catch(RejectedExecutionException error){result.completeExceptionally(error);}
        return prewarmRegion.thenApply(v->null);
    }
    public ActiveBatch.Submission<Snapshot> request(String dimension,int x,int z) {
        var nativeResult=requestInstallable(dimension,x,z);
        var snapshot=new CompletableFuture<Snapshot>();
        nativeResult.result().whenComplete((value,error)->{
            if(nativeResult.result().isCancelled())snapshot.cancel(false);
            else if(error!=null)snapshot.completeExceptionally(error);
            else snapshot.complete(value.snapshot());
        });
        // Cancellation must reach the actual subscriber; release still waits for native cleanup.
        snapshot.whenComplete((value,error)->{if(snapshot.isCancelled())nativeResult.result().cancel(false);});
        return new ActiveBatch.Submission<>(snapshot,nativeResult.released());
    }
    public ActiveBatch.Submission<ChunkSnapshots.Installable> requestInstallable(String dimension,int x,int z) {
        if(closed)return new ActiveBatch.Submission<>(CompletableFuture.failedFuture(new CancellationException("session ended")),CompletableFuture.completedFuture(null));
        return tasks.submitTracked(new Key(dimension,x,z));
    }
    private CompletableFuture<Map<Key,ChunkSnapshots.Installable>> generatePristine(List<Key> batch,java.util.function.BiConsumer<Key,ChunkSnapshots.Installable> publish) {
        var result=new CompletableFuture<Map<Key,ChunkSnapshots.Installable>>();batches.add(result);
        startPristine(batch,publish,result);return result;
    }
    private void startPristine(List<Key> batch,java.util.function.BiConsumer<Key,ChunkSnapshots.Installable> publish,CompletableFuture<Map<Key,ChunkSnapshots.Installable>> result) {
        startPristine(batch,publish,result,false);
    }
    private void startPristine(List<Key> batch,java.util.function.BiConsumer<Key,ChunkSnapshots.Installable> publish,CompletableFuture<Map<Key,ChunkSnapshots.Installable>> result,boolean prewarm) {
        long started=System.nanoTime();
        if(closed||!prewarm&&batch.stream().noneMatch(tasks::interested)){
            finishPristine(result,Map.of(),prewarm?new CancellationException("session ended"):null);return;
        }
        boolean rotate=server!=null&&server.decoratedChunks()>=MAX_DECORATED_CHUNKS;
        // Wait only on a future, never on the owner thread. A coherent world is retired
        // only when every batch referencing it has completed its native continuations.
        if(activeBatches>0&&(rotate||!resident)){
            idle.whenCompleteAsync((v,error)->startPristine(batch,publish,result,prewarm),owner);return;
        }
        var results=new LinkedHashMap<Key,ChunkSnapshots.Installable>();
        var ready=new ArrayList<CompletableFuture<?>>();boolean active=false;
        try {
            if(rotate){Measurements.candidate("working_set_rotation",started);releaseWorld();}
            open();if(activeBatches++==0)idle=new CompletableFuture<>();active=true;
            if(resident)retain(batch,prewarm);
            Measurements.candidate("world_open",started);
            var current=server;
            for(var center:batch)if(prewarm||tasks.interested(center)) {
                var level=current.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(center.dimension)));
                if(level==null)throw new IllegalArgumentException("unsupported dimension");
                var request=((CandidateChunkRequests)level.getChunkSource()).abto$request(center.x,center.z,ChunkStatus.INITIALIZE_LIGHT,true);
                if(prewarm){
                    ready.add(request.thenAccept(value->{
                        if(value.orElse(null)==null)throw new IllegalStateException("prewarm chunk unloaded before readiness");
                    }));
                    continue;
                }
                ready.add(request.thenComposeAsync(value->{
                    if(!tasks.interested(center))return CompletableFuture.completedFuture(null);
                    var access=value.orElse(null);
                    if(access==null)throw new IllegalStateException("candidate chunk unloaded before publication");
                    ChunkSnapshots.Capture copy;
                    if(access instanceof ProtoChunk proto&&!(access instanceof ImposterProtoChunk)){
                        copy=ChunkSnapshots.pristine(proto,level);
                    }else{
                        var chunk=access instanceof ImposterProtoChunk wrapped?wrapped.getWrapped():(LevelChunk)access;
                        for(var pos:List.copyOf(chunk.getBlockEntitiesPos()))chunk.getBlockEntity(pos);
                        copy=ChunkSnapshots.unlit(chunk);
                    }
                    var registry=level.registryAccess();
                    // Hold this batch/world until encoding AND owner publication complete.
                    // Closing cancels subscribers, not the cleanup needed by these futures.
                    if(!asynchronousSnapshots){
                        var snapshot=copy.installable(registry);results.put(center,snapshot);
                        Measurements.candidate("snapshot_ready",started);publish.accept(center,snapshot);
                        return CompletableFuture.completedFuture(null);
                    }
                    return CompletableFuture.supplyAsync(()->copy.installable(registry),snapshotCodec).thenAcceptAsync(snapshot->{
                        if(!tasks.interested(center))return;
                        results.put(center,snapshot);
                        Measurements.candidate("snapshot_ready",started);publish.accept(center,snapshot);
                    },current);
                },current));
            }
        }catch(Throwable error){ready.add(CompletableFuture.failedFuture(error));}
        boolean wasActive=active;
        CompletableFuture.allOf(ready.toArray(CompletableFuture[]::new)).whenCompleteAsync((v,error)->{
            Throwable failure=error;
            try {
                if(wasActive&&--activeBatches==0) {
                    try {
                        if(!resident||closed||server.decoratedChunks()>=MAX_DECORATED_CHUNKS) {
                            if(resident&&!closed)Measurements.candidate("working_set_rotation",started);
                            releaseWorld();
                        }else refreshResidency();
                    }finally{idle.complete(null);}
                }
            }catch(Throwable cleanup){if(failure==null)failure=cleanup;else failure.addSuppressed(cleanup);}
            Measurements.candidate("world_released",started);
            finishPristine(result,results,failure);
        },owner);
    }
    private void finishPristine(CompletableFuture<Map<Key,ChunkSnapshots.Installable>> result,Map<Key,ChunkSnapshots.Installable> values,Throwable error) {
        batches.remove(result);
        if(error==null)result.complete(values);else result.completeExceptionally(error);
        finishClose();
    }
    private Map<Key,ChunkSnapshots.Installable> generateBatch(List<Key> batch,java.util.function.BiConsumer<Key,ChunkSnapshots.Installable> publish) {
        if(closed)throw new CancellationException("session ended");
        long started=System.nanoTime();
        var results=new LinkedHashMap<Key,ChunkSnapshots.Installable>();
        try {
            if(batch.stream().noneMatch(tasks::interested))return results;
            open();
            if(resident)retain(batch);
            Measurements.candidate("world_open",started);
            // Requests may reuse bounded native RAM chunks; immutable snapshots are never cached.
            var neighbors=new LinkedHashSet<Key>();
            for(var center:batch)if(tasks.interested(center)) {
                int radius=pristine?0:1;
                for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++)neighbors.add(new Key(center.dimension,center.x+dx,center.z+dz));
            }
            var requests=new LinkedHashMap<Key,CompletableFuture<net.minecraft.server.level.ChunkResult<ChunkAccess>>>();
            for(var neighbor:neighbors) {
                if(closed||batch.stream().noneMatch(tasks::interested))return results;
                var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(neighbor.dimension)));
                if(level==null)throw new IllegalArgumentException("unsupported dimension");
                // Submit the bounded union first, allowing vanilla's dependency graph to overlap work.
                // Calling public getChunkFuture here would managedBlock and serialize the requests.
                requests.put(neighbor,((CandidateChunkRequests)level.getChunkSource()).abto$request(neighbor.x,neighbor.z,pristine?ChunkStatus.INITIALIZE_LIGHT:ChunkStatus.FULL,true));
            }
            if(!pristine) {
                // The legacy simulated test context may mutate neighbors during postprocessing.
                // Keep that phase's batch barrier; production pristine snapshots never simulate.
                for(var neighbor:neighbors) {
                    var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(neighbor.dimension)));
                    level.getChunkSource().getChunk(neighbor.x,neighbor.z,ChunkStatus.FULL,true);
                }
                for(var center:batch)if(tasks.interested(center)) {
                    var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(center.dimension)));
                    ((LevelChunk)level.getChunkSource().getChunk(center.x,center.z,ChunkStatus.FULL,true)).postProcessGeneration(level);
                }
            }
            for(var center:batch)if(tasks.interested(center)) {
                var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(center.dimension)));
                LevelChunk chunk;
                chunk=(LevelChunk)level.getChunkSource().getChunk(center.x,center.z,ChunkStatus.FULL,true);
                var lighting=level.getChunkSource().getLightEngine();lighting.tryScheduleUpdate();
                var lightReady=lighting.waitForPendingTasks(center.x,center.z);server.managedBlock(lightReady::isDone);lightReady.join();
                if(tasks.interested(center)) {
                    var copy=ChunkSnapshots.capture(chunk,level.getLightEngine());
                    var snapshot=copy.installable(level.registryAccess());
                    results.put(center,snapshot);
                    Measurements.candidate("snapshot_ready",started);
                    publish.accept(center,snapshot);
                }
            }
            return results;
        } catch(Exception e){throw new CompletionException(e);}
        finally {try{
            if(!resident||closed||server!=null&&server.decoratedChunks()>=MAX_DECORATED_CHUNKS){
                if(resident&&!closed)Measurements.candidate("working_set_rotation",started);
                releaseWorld();
            }else refreshResidency();
        }catch(Exception e){throw new CompletionException(e);}finally{Measurements.candidate("world_released",started);}}
    }
    private void open()throws Exception {
        if(server!=null)return;
        memory=Jimfs.newFileSystem(com.google.common.jimfs.Configuration.unix().toBuilder().setMaxSize(128L*1024*1024).build());
        storage=LevelStorageSource.createDefault(memory.getPath("/abto")).createAccess("candidate");
        if(stem==null)loadResources();
        if(closed)throw new CancellationException("session ended");
        server=new MemoryServer(storage,packs,stem,workers,pristine);
        worldsOpened.incrementAndGet();
        refreshPriorities();
    }
    private void loadResources()throws Exception {
        packs=ServerPacksSource.createVanillaTrustedRepository();
        var config=new WorldLoader.InitConfig(new WorldLoader.PackConfig(packs,WorldDataConfiguration.DEFAULT,false,false),Commands.CommandSelection.INTEGRATED,LevelBasedPermissionSet.ALL);
        long started=System.nanoTime();
        var loaded=WorldLoader.load(config,context->{
            var settings=WorldGenSettings.CODEC.parse(context.datapackWorldgen().createSerializationContext(JsonOps.INSTANCE),JsonParser.parseString(descriptor)).getOrThrow();
            // bake(empty) keeps the advertised generator instead of substituting default dimensions.
            var empty=new net.minecraft.core.MappedRegistry<net.minecraft.world.level.dimension.LevelStem>(Registries.LEVEL_STEM,com.mojang.serialization.Lifecycle.stable()).freeze();
            var dims=settings.dimensions().bake(empty);
            var data=new PrimaryLevelData(new LevelSettings("ABTO transient",GameType.SURVIVAL,LevelSettings.DifficultySettings.DEFAULT,false,context.dataConfiguration()),dims.specialWorldProperty(),dims.lifecycle());
            return new WorldLoader.DataLoadOutput<>(new LevelDataAndDimensions.WorldDataAndGenSettings(data,settings),dims.dimensionsRegistryAccess());
        },WorldStem::new,workers,task->clientOwner.execute(()->CandidateReloadScope.run(task,()->!closed,true)));
        stem=loaded.thenCompose(value->{
            resourcesPrepared.complete(null);Measurements.pipeline("resources_prepared",started);
            // WorldLoader also uses the owner for pack opening and reload callbacks.
            // Gate only the final tag commit, otherwise nothing loads during login.
            return registryReady.handleAsync((ignored,error)->{
                try{
                    if(error!=null)throw new CompletionException(error);
                    CandidateReloadScope.run(value.dataPackResources()::updateComponentsAndStaticRegistryTags,()->!closed);
                    Measurements.pipeline("resources_committed",started);return value;
                }catch(Throwable failure){value.close();throw failure;}
            },clientOwner);
        }).whenComplete((value,error)->{if(error!=null)resourcesPrepared.completeExceptionally(error);}).get(60,TimeUnit.SECONDS);
    }
    /** All native RAM chunks, resources and the in-memory filesystem die with the connection. */
    private void releaseWorld()throws Exception {
        WorldgenPriorities.remove(this);
        try {if(server!=null)server.release();}
        finally {
            server=null;residentRoots.clear();residentCenters.clear();residency.reset();
            try{if(storage!=null)storage.close();}finally{storage=null;if(memory!=null)memory.close();memory=null;}
        }
    }
    private void release()throws Exception {
        try{releaseWorld();}finally{try{if(stem!=null)stem.close();}finally{stem=null;packs=null;}}
    }
    private void finishClose(){
        if(!closed||!retirementArmed||!batches.isEmpty()||terminated.isDone())return;
        try{release();terminated.complete(null);}catch(Exception e){terminated.completeExceptionally(e);}
        finally{snapshotCodec.shutdown();workers.shutdownNow();owner.shutdown();}
    }
    @Override public synchronized void close(){if(!closeOnce.compareAndSet(false,true))return;closed=true;WorldgenPriorities.remove(this);registryReady.complete(null);resourcesPrepared.completeExceptionally(new CancellationException("session ended"));tasks.close();owner.execute(()->{retirementArmed=true;finishClose();});}
}
