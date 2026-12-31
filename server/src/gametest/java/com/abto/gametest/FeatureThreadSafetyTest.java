package com.abto.gametest;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.*;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.stateproviders.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** Concurrent production objects are compared with independent, untransformed vanilla class files. */
public final class FeatureThreadSafetyTest {
    private static final String PROVIDER=RandomizedIntStateProvider.class.getName(),TEMPLATE=StructureTemplate.class.getName();
    private static final class Originals extends ClassLoader {
        Originals(){super(FeatureThreadSafetyTest.class.getClassLoader());}
        @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException {
            if(!name.equals(PROVIDER)&&!name.equals(TEMPLATE)&&!name.startsWith(TEMPLATE+"$"))return super.loadClass(name,resolve);
            Class<?> type=findLoadedClass(name);
            if(type==null)try(var in=getParent().getResourceAsStream(name.replace('.','/')+".class")){
                if(in==null)throw new ClassNotFoundException(name);
                byte[] bytes=in.readAllBytes();type=defineClass(name,bytes,0,bytes.length);
            }catch(IOException error){throw new ClassNotFoundException(name,error);}
            if(resolve)resolveClass(type);return type;
        }
    }
    private static final BlockStateProvider SOURCE=new BlockStateProvider(){
        protected BlockStateProviderType<?> type(){return BlockStateProviderType.SIMPLE_STATE_PROVIDER;}
        public BlockState getState(WorldGenLevel level,RandomSource random,BlockPos pos){
            return switch(Math.floorMod(pos.getX(),3)){case 0->Blocks.WHEAT.defaultBlockState();case 1->Blocks.COCOA.defaultBlockState();default->Blocks.STONE.defaultBlockState();};
        }
    };
    private static Object fields(Object value)throws ReflectiveOperationException {
        if(value instanceof List<?> list){var result=new ArrayList<>();for(var item:list)result.add(fields(item));return result;}
        if(value!=null&&value.getClass().isRecord()&&value.getClass().getName().startsWith(TEMPLATE+"$")){
            var result=new ArrayList<>();for(var field:value.getClass().getRecordComponents())result.add(fields(field.getAccessor().invoke(value)));return result;
        }
        return value;
    }
    private static void lazyRace(boolean guarded)throws Exception {
        record Gate(CountDownLatch entered,CountDownLatch release){}
        var gate=new java.util.concurrent.atomic.AtomicReference<Gate>();
        var calls=new java.util.concurrent.atomic.AtomicInteger();Object expected=new Object();
        var raw=net.minecraftforge.common.util.ClearableLazy.concurrentOf(()->{
            calls.incrementAndGet();var g=gate.get();g.entered().countDown();
            try{if(!g.release().await(5,TimeUnit.SECONDS))throw new AssertionError("lazy supplier timeout");}
            catch(InterruptedException e){throw new RuntimeException(e);}return expected;
        });
        var cache=guarded?new com.abto.minecraft.FeatureStepCache<>(raw):raw;
        for(int cycle=0;cycle<2;cycle++){
            var current=new Gate(new CountDownLatch(1),new CountDownLatch(1));gate.set(current);
            var first=new CompletableFuture<Object>();var second=new CompletableFuture<Object>();
            Thread a=Thread.ofPlatform().daemon().start(()->{try{first.complete(cache.get());}catch(Throwable e){first.completeExceptionally(e);}});
            if(!current.entered().await(5,TimeUnit.SECONDS))throw new AssertionError("lazy initializer did not enter");
            Thread b=Thread.ofPlatform().daemon().start(()->{try{second.complete(cache.get());}catch(Throwable e){second.completeExceptionally(e);}});
            try{
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                while(b.getState()!=Thread.State.BLOCKED&&b.isAlive()&&System.nanoTime()<deadline)Thread.sleep(1);
                if(b.getState()!=Thread.State.BLOCKED)throw new AssertionError("lazy competing reader did not reach lock");
            }finally{current.release().countDown();}
            if(first.get(5,TimeUnit.SECONDS)!=expected)throw new AssertionError("lazy initializer result");
            Object follower=second.get(5,TimeUnit.SECONDS);
            if(!guarded){if(follower!=null)throw new AssertionError("original Forge race not reproduced");}
            else if(follower!=expected)throw new AssertionError("guarded lazy returned stale/null value");
            a.join();b.join();if(calls.get()!=cycle+1)throw new AssertionError("lazy initialized more than once per invalidation");
            cache.invalidate();
        }
    }
    public static void run(GameTestHelper test){
        try(var workers=Executors.newFixedThreadPool(8)){
            SurfaceSequenceParityTest.run();
            lazyRace(false);lazyRace(true);
            var field=net.minecraft.world.level.chunk.ChunkGenerator.class.getDeclaredField("featuresPerStep");field.setAccessible(true);
            if(!(field.get(test.getLevel().getChunkSource().getGenerator()) instanceof com.abto.minecraft.FeatureStepCache<?>))throw new AssertionError("native feature list guard absent: "+field.get(test.getLevel().getChunkSource().getGenerator()).getClass()+" methods="+Arrays.toString(net.minecraft.world.level.chunk.ChunkGenerator.class.getDeclaredMethods()));
            System.out.println("ABTO_FORGE_LAZY_RACE_PASS original_null_reproduced=true guarded_nonnull=true invalidation=true native_field_guarded=true");
            var loader=new Originals();var originalProvider=loader.loadClass(PROVIDER);
            if(Arrays.stream(RandomizedIntStateProvider.class.getDeclaredMethods()).noneMatch(m->m.getName().contains("abto$selectProperty"))
                ||Arrays.stream(originalProvider.getDeclaredMethods()).anyMatch(m->m.getName().contains("abto$selectProperty")))throw new AssertionError("provider oracle separation");
            var providerConstructor=originalProvider.getConstructor(BlockStateProvider.class,String.class,IntProvider.class);
            var shared=new RandomizedIntStateProvider(SOURCE,"age",UniformInt.of(0,2));
            var jobs=new ArrayList<Future<?>>();var start=new CyclicBarrier(8);
            for(int worker=0;worker<8;worker++){
                final int index=worker;
                jobs.add(workers.submit(()->{
                    var original=(BlockStateProvider)providerConstructor.newInstance(SOURCE,"age",UniformInt.of(0,2));
                    var a=RandomSource.create(index*131L);var b=RandomSource.create(index*131L);start.await();
                    for(int i=0;i<65536;i++){
                        var pos=new BlockPos(i+index,0,0);
                        if(shared.getState(null,a,pos)!=original.getState(null,b,pos))throw new AssertionError("provider state differs at "+pos);
                    }
                    if(a.nextLong()!=b.nextLong())throw new AssertionError("provider changed RNG consumption");return null;
                }));
            }
            for(var job:jobs)job.get(30,TimeUnit.SECONDS);
            var originalPalette=loader.loadClass(TEMPLATE+"$Palette");
            var originalInfo=loader.loadClass(TEMPLATE+"$StructureBlockInfo").getConstructor(BlockPos.class,BlockState.class,CompoundTag.class);
            var paletteConstructor=StructureTemplate.Palette.class.getDeclaredConstructor(List.class);paletteConstructor.setAccessible(true);
            var oldPaletteConstructor=originalPalette.getDeclaredConstructor(List.class);oldPaletteConstructor.setAccessible(true);
            var infos=new ArrayList<StructureTemplate.StructureBlockInfo>();var oldInfos=new ArrayList<>();
            var filters=List.of(Blocks.STONE,Blocks.OAK_PLANKS,Blocks.MOSSY_COBBLESTONE,Blocks.JIGSAW,Blocks.AIR);
            for(int i=0;i<32;i++){
                var pos=new BlockPos(i,3,-i);var state=filters.get(i%4).defaultBlockState();var nbt=new CompoundTag();
                nbt.putInt("placement_priority",i%7);nbt.putInt("selection_priority",i%5);
                infos.add(new StructureTemplate.StructureBlockInfo(pos,state,nbt));oldInfos.add(originalInfo.newInstance(pos,state,nbt.copy()));
            }
            var palette=paletteConstructor.newInstance(infos);var oracle=oldPaletteConstructor.newInstance(oldInfos);
            var oldBlocks=originalPalette.getMethod("blocks",Block.class);var expected=new HashMap<Block,Object>();
            for(var filter:filters)expected.put(filter,fields(oldBlocks.invoke(oracle,filter)));
            var expectedJigsaws=fields(originalPalette.getMethod("jigsaws").invoke(oracle));
            jobs.clear();
            for(int worker=0;worker<8;worker++){
                final int index=worker;
                jobs.add(workers.submit(()->{
                    start.await();
                    for(int i=0;i<2048;i++){
                        var filter=filters.get((i+index)%filters.size());
                        if(!expected.get(filter).equals(fields(palette.blocks(filter)))||!expectedJigsaws.equals(fields(palette.jigsaws())))
                            throw new AssertionError("palette fields/order differ");
                    }
                    return null;
                }));
            }
            for(var job:jobs)job.get(30,TimeUnit.SECONDS);
            System.out.println("ABTO_FEATURE_THREAD_SAFETY_PASS provider_comparisons=524288 palette_queries=16384 workers=8 original_class_files=true rng_equal=true");test.succeed();
        }catch(Throwable error){error.printStackTrace();throw new RuntimeException("feature thread safety",error);}
    }
}
