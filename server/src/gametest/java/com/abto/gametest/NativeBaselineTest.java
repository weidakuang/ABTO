package com.abto.gametest;

import com.abto.core.*;
import com.abto.minecraft.*;
import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.server.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;

/** Independent field comparison, real promotion, and read-only block-entity extraction. */
public final class NativeBaselineTest {
    public static void run(GameTestHelper test) {
        var owner=test.getLevel().getServer();
        long unaryBefore=com.abto.minecraft.density.DensityCompiler.executedBulkUnaryFills();
        long samplesBefore=com.abto.minecraft.density.DensityCompiler.executedNoiseLeafSamples();
        if(Boolean.getBoolean("abto.auditTiledOrder")){
            for(var level:owner.getAllLevels())check(OrderTestRules.version(level)==3,"tiled preset inactive");
            String descriptor=com.abto.minecraft.AuthorityDescriptor.of(owner);
            check(GenerationDescriptor.ordered(descriptor)&&descriptor.contains(OrderTestRules.codec()),"tiled codec missing");
            for(String old:List.of("abto:ordered_noise_v1","abto:ordered_noise_v2"))
                check(!Arrays.equals(GenerationDescriptor.fingerprint(descriptor),GenerationDescriptor.fingerprint(descriptor.replace(OrderTestRules.codec(),old))),"order fingerprint collision");
            if(Boolean.getBoolean("abto.auditColumnOrder")){
                PieceFieldTest.compare();
                for(var level:owner.getAllLevels()){
                    var column=(ColumnNoiseGenerator)level.getChunkSource().getGenerator();
                    if(level!=owner.overworld())check(column.terrain()==column.generatorSettings().value(),"extra dimension terrain change");
                }
                for(var old:List.of("abto:ordered_noise_v3","abto:ordered_noise_v4"))
                    check(!Arrays.equals(GenerationDescriptor.fingerprint(descriptor),GenerationDescriptor.fingerprint(
                            descriptor.replace(OrderTestRules.codec(),old))),"column fingerprint collision");
                var level=owner.overworld();
                var cache=level.getChunkSource();
                var optimized=(ColumnNoiseGenerator)cache.getGenerator();
                var reference=new WideNoiseGenerator(optimized.getBiomeSource(),optimized.generatorSettings());
                int samples=0;
                for(int i=0;i<64;i++){
                    int x=(i-32)*4096+(i&15),z=(i-8)*208+(i*11&15);
                    var left=optimized.getBaseColumn(x,z,level,cache.randomState());
                    var right=reference.getBaseColumn(x,z,level,cache.randomState());
                    for(int y=level.getMinY();y<=level.getMaxY();y++){
                        check(left.getBlock(y)==right.getBlock(y),"structure column mismatch "+x+","+y+","+z);
                        samples++;
                    }
                    for(var type:List.of(Heightmap.Types.OCEAN_FLOOR_WG,Heightmap.Types.WORLD_SURFACE_WG))
                        check(optimized.getBaseHeight(x,z,type,level,cache.randomState())==reference.getBaseHeight(x,z,type,level,cache.randomState()),"structure height mismatch");
                }
                System.out.println("ABTO_COLUMN_PROBES heights=128 blocks="+samples);
                var state=cache.getGeneratorState();
                var sets=level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET);
                var baseline=ChunkGeneratorStructureState.createForNormal(cache.randomState(),state.getLevelSeed(),cache.getGenerator().getBiomeSource(),sets);
                int checked=0;
                for(var set:state.possibleStructureSets()){
                    if(!(set.value().placement() instanceof net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement placement))continue;
                    var local=state.getRingPositionsFor(placement);
                    var full=baseline.getRingPositionsFor(placement);
                    check(local instanceof LocalRings&&full!=null&&full.size()==local.size(),"ring mode");
                    check(!local.contains(new ChunkPos(65536,65536)),"unexpected stronghold");
                    for(int i=full.size()-1;i>=0;i--){
                        check(local.contains(full.get(i))&&local.get(i).equals(full.get(i)),"ring mismatch "+i);
                        var pos=full.get(i);var near=new ChunkPos(pos.x()+1,pos.z()-1);
                        check(local.contains(near)==full.contains(near),"ring false positive");
                        checked++;
                    }
                }
                check(checked==128,"wrong stronghold count");
                System.out.println("ABTO_COLUMN_ACTIVE dimensions=3 rings="+checked);
            }
            if(Boolean.getBoolean("abto.auditWideOrder")){
                for(var level:owner.getAllLevels()){
                    var wide=(WideNoiseGenerator)level.getChunkSource().getGenerator();
                    var original=wide.generatorSettings().value();
                    if(level==owner.overworld()){
                        var noise=wide.terrain().noiseSettings();
                        check(noise.getCellWidth()==16&&noise.getCellHeight()==16,"wrong overworld sampler");
                        check(wide.terrain().noiseRouter()==original.noiseRouter()&&wide.terrain().surfaceRule()==original.surfaceRule()
                            &&wide.terrain().isAquifersEnabled()&&wide.terrain().oreVeinsEnabled(),"missing overworld inputs");
                    }else check(wide.terrain()==original,"unintended terrain change");
                }
                check(!Arrays.equals(GenerationDescriptor.fingerprint(descriptor),GenerationDescriptor.fingerprint(
                        descriptor.replace(OrderTestRules.codec(),"abto:ordered_noise_v3"))),"wide fingerprint collision");
                System.out.println("ABTO_WIDE_ACTIVE dimensions=3 distinct=true");
            }
            System.out.println("ABTO_TILED_ACTIVE dimensions=3 descriptor_versioned=true fingerprint_distinct=true");
        }
        if(Boolean.getBoolean("abto.auditCompactOrder")){
            for(var level:owner.getAllLevels())check(level.getChunkSource().getGenerator() instanceof CompactOrderedNoiseGenerator,"compact preset not active in "+level.dimension());
            String descriptor=com.abto.minecraft.AuthorityDescriptor.of(owner);
            check(GenerationDescriptor.ordered(descriptor)&&descriptor.contains("abto:ordered_noise_v2")&&!descriptor.contains("abto:ordered_noise_v1"),"compact codec not preserved in descriptor");
            check(!Arrays.equals(GenerationDescriptor.fingerprint(descriptor),GenerationDescriptor.fingerprint(descriptor.replace("abto:ordered_noise_v2","abto:ordered_noise_v1"))),"different generation order shared fingerprint");
            System.out.println("ABTO_COMPACT_ORDER_ACTIVE dimensions=3 descriptor_versioned=true fingerprint_distinct=true");
        }
        AuthorityResidencyTest.run(test.getLevel());
        detachedEntities(test.getLevel());
        passThrough(test.getLevel());
        var engine=new MemoryGeneration(com.abto.minecraft.AuthorityDescriptor.of(owner),owner,true,true);
        int[] count={0};
        if(Boolean.getBoolean("abto.auditQueueDiagnostic"))for(int seconds:new int[]{30,60,90})
            CompletableFuture.delayedExecutor(seconds,TimeUnit.SECONDS).execute(NativeBaselineTest::dumpGenerationQueue);
        CompletableFuture<Void> chain=WorldgenPriorityTest.run(test.getLevel())
            .thenCompose(v->loadingCallback(test.getLevel())).thenCompose(v->encodingLifetime(test.getLevel()));
        for(var level:owner.getAllLevels())for(var p:List.of(new ChunkPos(8,-8),new ChunkPos(-5,0),new ChunkPos(511,514))) {
            chain=chain.thenCompose(ignored->{
                var independent=NoiseGenerationTest.generateReleased(engine,level.dimension().identifier().toString(),p.x(),p.z());
                if(Boolean.getBoolean("abto.auditQueueDiagnostic")){
                    System.out.println("ABTO_CASE_START "+level.dimension()+" "+p);
                    independent.whenComplete((v,e)->System.out.println("ABTO_CASE_INDEPENDENT "+level.dimension()+" "+p+" error="+e));
                }
                return AuthorityDeterminismTest.authority(level,p.x(),p.z()).whenComplete((v,e)->{
                    if(Boolean.getBoolean("abto.auditQueueDiagnostic"))System.out.println("ABTO_CASE_AUTHORITY "+level.dimension()+" "+p+" error="+e);
                }).thenCompose(authority->
                    CompletableFuture.supplyAsync(()->GeneratedBaselines.request(level,p.x(),p.z()),owner).thenCompose(f->f)
                    .thenCombine(independent,(captured,client)->{
                        check(captured!=null,"native generation artifact missing "+level.dimension()+" "+p);
                        var result=DeterminismAuditTest.compare(captured,client,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                        System.out.println("ABTO_NATIVE_BASELINE_CASE "+level.dimension().identifier()+" "+p+" "+new com.google.gson.Gson().toJson(result));
                        check(Boolean.TRUE.equals(result.get("equal")),"native pristine/independent fields differ");
                        count[0]++;return (Void)null;
                    }));
            });
        }
        // Regression from a real 32x32 view: the first center decorates a distant
        // dependency that vanilla ticket maintenance previously discarded. Replaying
        // it into retained neighbors produced two extra coal ores on the second request.
        chain=chain.thenCompose(v->NoiseGenerationTest.generateReleased(engine,"minecraft:overworld",65536,65536))
            .thenCompose(v->AuthorityDeterminismTest.authority(owner.overworld(),65535,65547))
            .thenCompose(v->CompletableFuture.supplyAsync(()->GeneratedBaselines.request(owner.overworld(),65535,65547),owner).thenCompose(f->f))
            .thenCompose(pristine->NoiseGenerationTest.generateReleased(engine,"minecraft:overworld",65535,65547).thenAccept(candidate->{
                var level=owner.overworld();
                var fields=DeterminismAuditTest.compare(pristine,candidate,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                check(Boolean.TRUE.equals(fields.get("equal")),"dependency replay changed edge ores: "+fields);
                System.out.println("ABTO_DEPENDENCY_RESIDENCY_PASS fresh_authority_fields_equal=true edge_ore_regression=true");
            }));
        if(Boolean.getBoolean("abto.auditRotateWorkingSet"))chain=chain.thenRun(()->{
            check(engine.worldsOpened()>=11,"bounded working set did not rotate between requests");
            System.out.println("ABTO_WORKING_SET_ROTATION_PASS worlds="+engine.worldsOpened()+" fields_equal=true");
        });
        else chain=chain.thenCompose(v->NoiseGenerationTest.generateReleased(engine,"minecraft:overworld",65537,65536))
            .thenCompose(secondWarm->NoiseGenerationTest.generateReleased(engine,"minecraft:overworld",65536,65536).thenCompose(warm->{
                // Both submissions run in one owner-thread completion and join the same
                // next batch. The warm result must be published while the cold one runs.
                var cold=engine.request("minecraft:overworld",65664,65664);
                var ready=engine.request("minecraft:overworld",65536,65536);
                var checked=ready.result().thenCompose(snapshot->{
                    check(!cold.result().isDone(),"ready result waited behind the earlier cold request");
                    var level=owner.overworld();
                    check(Boolean.TRUE.equals(DeterminismAuditTest.compare(warm,snapshot,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount()).get("equal")),"early publication changed fields");
                    // Submit AFTER the first batch has started. The owner's event loop
                    // must admit this request while the old cold dependency graph runs.
                    var later=engine.request("minecraft:overworld",65537,65536);
                    return later.result().thenAccept(value->{
                        check(!cold.result().isDone(),"later batch waited for earlier cold generation");
                        check(Boolean.TRUE.equals(DeterminismAuditTest.compare(secondWarm,value,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount()).get("equal")),"later batch changed fields");
                        System.out.println("ABTO_ASYNC_ADMISSION_PASS later_batch_completed_before_cold=true fields_equal=true");
                    }).thenCombine(later.released(),(a,b)->(Void)null);
                });
                return CompletableFuture.allOf(checked,cold.result(),ready.released(),cold.released()).thenRun(()->
                    System.out.println("ABTO_READY_PUBLICATION_PASS earlier_cold_still_running=true fields_equal=true cleanup_complete=true"));
            }));
        if(Boolean.getBoolean("abto.experimentalCandidateCodec")&&!Boolean.getBoolean("abto.auditRotateWorkingSet"))chain=chain.thenCompose(v->candidateEncodingLifetime(engine));
        var done=chain.orTimeout(240,TimeUnit.SECONDS);boolean[] handled={false};
        test.onEachTick(()->{if(!done.isDone()||handled[0])return;handled[0]=true;
            try{done.join();check(count[0]==9,"native baseline matrix incomplete");
                if(com.abto.minecraft.AbtoConfig.options().parallelGeneration()){
                    check(C2meGeneration.metadataReferenceTasks()>0,"native structure reference footprint optimization not exercised");
                    System.out.println("ABTO_METADATA_REFERENCES_ACTIVE tasks="+C2meGeneration.metadataReferenceTasks());
                    check(C2meGeneration.naturalFeatureTasks()>0,"natural feature path not exercised");
                    if(AbtoConfig.options().generationThreads()>1)check(C2meGeneration.peakNaturalFeatures()>1,"natural feature bodies never overlapped in one world");
                    System.out.println("ABTO_NATURAL_FEATURES_ACTIVE tasks="+C2meGeneration.naturalFeatureTasks()+" same_world_peak="+C2meGeneration.peakNaturalFeatures());
                    long mapped=com.abto.minecraft.density.DensityMapping.mappedNodes(),reused=com.abto.minecraft.density.DensityMapping.reusedNodes();
                    check(mapped>0&&reused>0,"density graph mapping did not run in native generation");
                    System.out.println("ABTO_MAPPING_NATIVE_ACTIVE nodes="+mapped+" reused="+reused);
                }
                if(AbtoConfig.options().densityCompiler()){
                    long bound=com.abto.minecraft.density.DensityCompiler.boundFunctions();
                    check(bound>9,"density compiler did not run in native generation");
                    System.out.println("ABTO_DENSITY_NATIVE_ACTIVE functions="+bound+" templates="+com.abto.minecraft.density.DensityCompiler.compiledTemplates());
                    if(Boolean.getBoolean("abto.experimentalBulkUnary")){
                        long fills=com.abto.minecraft.density.DensityCompiler.executedBulkUnaryFills()-unaryBefore;
                        check(fills>0,"bulk unary fusion never executed in actual generation");
                        System.out.println("ABTO_BULK_UNARY_NATIVE_ACTIVE fills="+fills);
                    }
                    if(Boolean.getBoolean("abto.experimentalNoiseLeafCompiler")){
                        long fills=com.abto.minecraft.density.DensityCompiler.executedNoiseLeafSamples()-samplesBefore;
                        check(fills>0,"compiled noise leaf samples never executed in actual generation");
                        System.out.println("ABTO_NOISE_LEAF_ACTIVE samples="+fills);
                        long wrapped=com.abto.minecraft.density.ClimateCompiler.compiledWrappedSamplers();
                        check(wrapped>0,"chunk climate sampler entry did not compile");
                        System.out.println("ABTO_WRAPPED_CLIMATE_ACTIVE samplers="+wrapped);
                    }
                    if(Boolean.getBoolean("abto.experimentalFixedDensityBounds")){
                        long limits=com.abto.minecraft.density.DensityCompiler.boundFixedLimits();
                        check(limits>0,"fixed bounds did not bind in native generation");
                        System.out.println("ABTO_DENSITY_BOUNDS_NATIVE_ACTIVE limits="+limits);
                    }
                    long splines=com.abto.minecraft.density.SplineCompiler.boundFunctions();
                    check(splines>0,"spline compiler did not run in native generation");
                    System.out.println("ABTO_SPLINE_NATIVE_ACTIVE functions="+splines+" templates="+com.abto.minecraft.density.SplineCompiler.compiledTemplates());
                    long noiseNodes=com.abto.minecraft.density.DensityCompiler.boundNoiseNodes();
                    check(noiseNodes>0,"noise expression compilation did not run in native generation");
                    System.out.println("ABTO_NOISE_EXPRESSION_NATIVE_ACTIVE nodes="+noiseNodes);
                    long intervalNodes=com.abto.minecraft.density.DensityCompiler.boundIntervalNodes();
                    check(intervalNodes>0,"interval selection compilation did not run in native generation");
                    System.out.println("ABTO_INTERVAL_SELECT_NATIVE_ACTIVE nodes="+intervalNodes);
                    long climateStates=com.abto.minecraft.density.ClimateCompiler.publishedStates(),climateChannels=com.abto.minecraft.density.ClimateCompiler.optimizedChannels();
                    check(climateStates>0&&climateChannels>0,"climate compiler did not run in native generation");
                    System.out.println("ABTO_CLIMATE_NATIVE_ACTIVE states="+climateStates+" channels="+climateChannels+" samplers="+com.abto.minecraft.density.ClimateCompiler.optimizedSamplers());
                    long surfaceNodes=com.abto.minecraft.density.DensityCompiler.boundSurfaceNodes();
                    check(surfaceNodes>0,"surface search compilation did not run in native generation");
                    System.out.println("ABTO_FIND_TOP_SURFACE_NATIVE_ACTIVE nodes="+surfaceNodes);
                    long interpolators=com.abto.minecraft.density.DensityCompiler.boundInterpolatorNodes();
                    if(Boolean.getBoolean("abto.experimentalInterpolatorArrays")){
                        long arrays=com.abto.minecraft.density.DensityCompiler.boundInterpolatorArrays();
                        check(arrays>0,"array interpolation was not active in native generation");
                        System.out.println("ABTO_INTERPOLATOR_ARRAY_NATIVE_ACTIVE bindings="+arrays);
                    }
                    if(Boolean.getBoolean("abto.experimentalCacheOnceCompiler")){
                        long once=com.abto.minecraft.density.DensityCompiler.boundCacheOnceNodes();
                        check(once>0,"CacheOnce compiler never activated in actual generation");
                        System.out.println("ABTO_CACHE_ONCE_NATIVE_ACTIVE nodes="+once);
                    }
                    check(interpolators>0,"interpolator fast entry did not bind in native generation");
                    System.out.println("ABTO_INTERPOLATOR_NATIVE_ACTIVE nodes="+interpolators);
                    if(Boolean.getBoolean("abto.experimentalCache2DCompiler")){
                        long caches=com.abto.minecraft.density.DensityCompiler.boundCache2DNodes();
                        check(caches>0,"Cache2D compilation did not bind in native generation");
                        System.out.println("ABTO_CACHE2D_NATIVE_ACTIVE nodes="+caches);
                    }
                }
                if(Boolean.getBoolean("abto.auditColumnOrder")){
                    ServiceCpuTest.run(owner.overworld());
                    long rocks=com.abto.minecraft.ColumnNoiseGenerator.verifiedRocks();
                    check(rocks>0,"V5 direct rock writes inactive");
                    System.out.println("ABTO_ROCK_COUNTS_PASS writes="+rocks);
                    long kernelSamples=SectionKernel.verifiedSamples();
                    check(kernelSamples>0,"V5 density kernel inactive");
                    System.out.println("ABTO_KERNEL_BITWISE samples="+kernelSamples);
                }
                System.out.println("ABTO_NATIVE_BASELINE_PASS comparisons=9 detached_entities=true authoritative_generation_reused=true");test.succeed();
            }catch(Throwable error){error.printStackTrace();test.fail("native baselines: "+error);}
            finally{engine.close();}
        });
    }
    private static CompletableFuture<Void> candidateEncodingLifetime(MemoryGeneration engine){
        var gate=new CompletableFuture<Void>();
        try{
            var field=MemoryGeneration.class.getDeclaredField("snapshotCodec");field.setAccessible(true);
            var codec=(ThreadPoolExecutor)field.get(engine);
            var ownerField=MemoryGeneration.class.getDeclaredField("owner");ownerField.setAccessible(true);
            var owner=(Executor)ownerField.get(engine);
            var entered=new ArrayList<CompletableFuture<Void>>();
            for(int i=0;i<codec.getCorePoolSize();i++){
                var ready=new CompletableFuture<Void>();entered.add(ready);
                codec.execute(()->{ready.complete(null);gate.join();});
            }
            return CompletableFuture.allOf(entered.toArray(CompletableFuture[]::new)).thenCompose(v->{
                var pending=engine.request("minecraft:overworld",65536,65536);
                return waitForCodec(codec,System.nanoTime()+TimeUnit.SECONDS.toNanos(15)).thenCompose(ignored->
                    CompletableFuture.runAsync(()->{
                        check(!pending.result().isDone(),"candidate published before encoding");
                        engine.close();
                        check(!engine.terminated().isDone(),"candidate world released with frozen copy queued");
                        check(!pending.released().isDone(),"candidate credit released before encoding cleanup");
                        check(pending.result().isCancelled(),"closed candidate subscriber not cancelled");
                    },owner)
                ).whenComplete((ignored,error)->gate.complete(null)).thenCompose(ignored->
                    CompletableFuture.allOf(engine.terminated(),pending.released())
                ).thenRun(()->System.out.println("ABTO_CANDIDATE_ENCODING_PASS owner_responsive=true close_waits=true cancelled=true released=true"));
            }).orTimeout(30,TimeUnit.SECONDS).whenComplete((v,error)->gate.complete(null));
        }catch(ReflectiveOperationException error){gate.complete(null);return CompletableFuture.failedFuture(error);}
    }
    private static CompletableFuture<Void> waitForCodec(ThreadPoolExecutor codec,long deadline){
        if(!codec.getQueue().isEmpty())return CompletableFuture.completedFuture(null);
        if(System.nanoTime()>deadline)return CompletableFuture.failedFuture(new AssertionError("candidate codec queue never used"));
        return CompletableFuture.runAsync(()->{},CompletableFuture.delayedExecutor(10,TimeUnit.MILLISECONDS)).thenCompose(v->waitForCodec(codec,deadline));
    }
    private static CompletableFuture<Void> encodingLifetime(ServerLevel level){
        var owner=level.getServer();var gate=new CompletableFuture<Void>();var entered=new CompletableFuture<ChunkAccess>();
        var pos=new ChunkPos(1024,1024);
        C2meGeneration.pristineObserver((l,chunk)->{
            if(l==level&&chunk.getPos().equals(pos)){
                entered.complete(chunk);
                return gate.thenCompose(v->GeneratedBaselines.capture(l,chunk));
            }
            return GeneratedBaselines.capture(l,chunk);
        });
        var authority=AuthorityDeterminismTest.authority(level,pos.x(),pos.z());
        var checked=entered.orTimeout(30,TimeUnit.SECONDS).thenAcceptAsync(chunk->{
            try{
                check(owner.isSameThread(),"owner heartbeat did not execute during encoding wait");
                check(!authority.isDone(),"terrain published before baseline encoding completed");
                check(chunk.getPersistedStatus().isBefore(net.minecraft.world.level.chunk.status.ChunkStatus.INITIALIZE_LIGHT),"initial-light stage published early");
                if(AbtoConfig.options().parallelGeneration()){
                    var field=C2meGeneration.class.getDeclaredField("executor");field.setAccessible(true);var pool=field.get(null);boolean held=false;
                    synchronized(pool){
                        var f=pool.getClass().getDeclaredField("running");f.setAccessible(true);
                        for(var job:(Collection<?>)f.get(pool)){
                            var action=job.getClass().getDeclaredField("action");action.setAccessible(true);var closure=action.get(job);
                            for(var captured:closure.getClass().getDeclaredFields()){
                                captured.setAccessible(true);if(captured.get(closure)==chunk)held=true;
                            }
                        }
                    }
                    check(held,"generation admission released before asynchronous encoding completed");
                }
            }catch(ReflectiveOperationException error){throw new CompletionException(error);}
            finally{gate.complete(null);}
        },owner);
        return checked.thenCompose(v->authority).whenComplete((v,error)->{
            gate.complete(null);C2meGeneration.pristineObserver(GeneratedBaselines::capture);
        }).thenRun(()->System.out.println("ABTO_ENCODING_LIFETIME_PASS owner_responsive=true stage_unpublished=true admission_held=true then_completed=true"));
    }
    private static void dumpGenerationQueue(){
        try{
            var field=C2meGeneration.class.getDeclaredField("executor");field.setAccessible(true);Object pool=field.get(null);
            if(pool==null)return;
            synchronized(pool){
                for(String name:List.of("running","pending")){
                    var f=pool.getClass().getDeclaredField(name);f.setAccessible(true);var jobs=(Collection<?>)f.get(pool);
                    System.out.println("ABTO_QUEUE_DIAGNOSTIC "+name+"="+jobs.size());int limit=0;
                    for(var job:jobs){
                        if(limit++>=10)break;
                        var action=job.getClass().getDeclaredField("action");action.setAccessible(true);var closure=action.get(job);
                        var details=new ArrayList<String>();
                        for(var value:closure.getClass().getDeclaredFields()){
                            value.setAccessible(true);var v=value.get(closure);
                            if(v instanceof net.minecraft.world.level.chunk.status.ChunkStep step)details.add("status="+step.targetStatus());
                            if(v instanceof net.minecraft.world.level.chunk.status.WorldGenContext context)details.add("world="+context.level());
                            if(v instanceof ChunkAccess chunk)details.add("chunk="+chunk.getPos()+" persisted="+chunk.getPersistedStatus());
                        }
                        System.out.println("ABTO_QUEUE_JOB "+name+" "+details);
                    }
                }
            }
            System.out.println("ABTO_QUEUE_DEPENDENCIES "+OrderedGeneration.activeDependencyPositions());
        }catch(Throwable e){e.printStackTrace();}
    }
    private static void detachedEntities(ServerLevel level) {
        var proto=new ProtoChunk(new ChunkPos(100,100),UpgradeData.EMPTY,level,level.palettedContainerFactory(),null);
        var chestPos=new BlockPos(1601,80,1601);var signPos=chestPos.above();
        proto.setBlockState(chestPos,Blocks.CHEST.defaultBlockState(),0);
        var chest=new ChestBlockEntity(chestPos,Blocks.CHEST.defaultBlockState());
        chest.setItem(0,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND,37));proto.setBlockEntity(chest);
        proto.setBlockState(signPos,Blocks.OAK_SIGN.defaultBlockState(),0);
        var sign=new SignBlockEntity(signPos,Blocks.OAK_SIGN.defaultBlockState());
        sign.setLevel(level);
        sign.setText(sign.getFrontText().setMessage(0,net.minecraft.network.chat.Component.literal("ABTO immutable baseline")),true);
        proto.setBlockEntityNbt(sign.saveWithFullMetadata(level.registryAccess()));
        Heightmap.primeHeightmaps(proto,EnumSet.allOf(Heightmap.Types.class));
        var before=chest.saveWithFullMetadata(level.registryAccess());var pending=proto.getBlockEntityNbts().get(signPos).copy();
        var copy=ChunkSnapshots.pristine(proto,level);var captured=copy.canonical(level.registryAccess());
        check(chest.getLevel()==null&&!chest.isRemoved(),"capture attached/mutated authoritative entity lifecycle");
        check(before.equals(chest.saveWithFullMetadata(level.registryAccess()))&&pending.equals(proto.getBlockEntityNbts().get(signPos)),"capture changed inventory/pending data");
        check(proto.getBlockEntities().size()==1&&proto.getBlockEntityNbts().size()==1,"capture promoted authoritative pending entities");
        var nativeView=new LevelChunk(level,proto,null);for(var pos:List.copyOf(nativeView.getBlockEntitiesPos()))nativeView.getBlockEntity(pos);
        var expected=ChunkSnapshots.capture(nativeView,level.getLightEngine()).withDeferredLighting().canonical(level.registryAccess());
        check(Boolean.TRUE.equals(DeterminismAuditTest.compare(expected,captured,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount()).get("equal")),"detached public fields differ from native promotion");
        check(chest.getItem(0).getCount()==37,"inventory changed");
        System.out.println("ABTO_NATIVE_BASELINE_ENTITIES_PASS pending_sign=true inventory_preserved=true no_authority_registration=true");
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static CompletableFuture<Void> loadingCallback(ServerLevel level){
        if(!AbtoConfig.options().parallelGeneration())return CompletableFuture.completedFuture(null);
        var owner=level.getServer();var calls=new java.util.concurrent.atomic.AtomicIntegerArray(2);
        var observed=List.of(new CompletableFuture<Void>(),new CompletableFuture<Void>());
        var chunks=new ArrayList<ProtoChunk>();
        for(int i=0;i<2;i++){
            final int index=i;
            var chunk=new ProtoChunk(new ChunkPos(100+i,102),UpgradeData.EMPTY,level,level.palettedContainerFactory(),null){
                @Override public Map<net.minecraft.world.level.levelgen.structure.Structure,net.minecraft.world.level.levelgen.structure.StructureStart> getAllStarts(){
                    check(owner.isSameThread(),"structure callback read chunk off owner thread");
                    calls.incrementAndGet(index);observed.get(index).complete(null);return super.getAllStarts();
                }
            };
            chunk.setPersistedStatus(net.minecraft.world.level.chunk.status.ChunkStatus.FULL);chunks.add(chunk);
        }
        var context=new net.minecraft.world.level.chunk.status.WorldGenContext(level,level.getChunkSource().getGenerator(),owner.getStructureManager(),level.getChunkSource().getLightEngine(),owner,null);
        var step=net.minecraft.world.level.chunk.status.ChunkPyramid.LOADING_PYRAMID.getStepTo(net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_STARTS);
        long before=C2meGeneration.nativeLoadingCallbacks();
        return CompletableFuture.runAsync(()->{
            check(!owner.isSameThread(),"callback fixture must originate on a worker");
            var nativeResult=step.task().doWork(context,step,null,chunks.get(0));
            var actual=C2meGeneration.apply(step.task(),context,step,null,chunks.get(1));
            check(nativeResult.isDone()&&actual.isDone(),"native structure load callback unnecessarily queued for generation");
            check(nativeResult.join()==chunks.get(0)&&actual.join()==chunks.get(1),"structure load changed chunk identity");
        }).thenCompose(v->CompletableFuture.allOf(observed.get(0),observed.get(1)).orTimeout(10,TimeUnit.SECONDS)).thenRun(()->{
            check(calls.get(0)==1&&calls.get(1)==1,"structure callback missing or duplicated");
            check(C2meGeneration.nativeLoadingCallbacks()>before,"native callback fast path not exercised");
            System.out.println("ABTO_LOADING_CALLBACK_PASS native_calls=1 optimized_calls=1 owner_thread=true immediate_stage=true");
        });
    }
    private static void passThrough(ServerLevel level){
        if(!AbtoConfig.options().parallelGeneration())return;
        var chunk=new ProtoChunk(new ChunkPos(100,101),UpgradeData.EMPTY,level,level.palettedContainerFactory(),null);
        var marker=new BlockPos(1601,80,1617);chunk.setBlockState(marker,Blocks.DIAMOND_BLOCK.defaultBlockState(),0);
        chunk.setPersistedStatus(net.minecraft.world.level.chunk.status.ChunkStatus.FULL);
        var context=new net.minecraft.world.level.chunk.status.WorldGenContext(level,level.getChunkSource().getGenerator(),level.getServer().getStructureManager(),level.getChunkSource().getLightEngine(),level.getServer(),null);
        long queued=C2meGeneration.submittedTasks(),before=C2meGeneration.nativePassThroughTasks();
        var stages=List.of(net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_REFERENCES,net.minecraft.world.level.chunk.status.ChunkStatus.BIOMES,
            net.minecraft.world.level.chunk.status.ChunkStatus.NOISE,net.minecraft.world.level.chunk.status.ChunkStatus.SURFACE,net.minecraft.world.level.chunk.status.ChunkStatus.CARVERS,
            net.minecraft.world.level.chunk.status.ChunkStatus.FEATURES,net.minecraft.world.level.chunk.status.ChunkStatus.SPAWN);
        for(var stage:stages){
            var step=net.minecraft.world.level.chunk.status.ChunkPyramid.LOADING_PYRAMID.getStepTo(stage);
            // Native task is the oracle; null dependency cache is intentional:
            // loading no-ops must not acquire/access any neighboring chunk.
            var nativeResult=step.task().doWork(context,step,null,chunk);
            var actual=C2meGeneration.apply(step.task(),context,step,null,chunk);
            check(nativeResult.isDone()&&actual.isDone()&&actual.join()==nativeResult.join(),"loading pass-through became queued or changed result");
            check(chunk.getBlockState(marker)==Blocks.DIAMOND_BLOCK.defaultBlockState(),"loading no-op changed block data");
        }
        check(C2meGeneration.submittedTasks()==queued&&C2meGeneration.nativePassThroughTasks()-before==7,"loading no-ops entered generation scheduler");
        System.out.println("ABTO_LOADING_PASSTHROUGH_PASS stages=7 queued=0 native_result=true");
    }
}
