package com.abto.gametest;

import java.io.IOException;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;

/** The original Aquifer class files (including their nest) are the independent oracle. */
public final class AquiferParityTest {
    private static final String NAME="net.minecraft.world.level.levelgen.Aquifer";
    private static final class Originals extends ClassLoader {
        Originals(){super(AquiferParityTest.class.getClassLoader());}
        @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException {
            if(!name.equals(NAME)&&!name.startsWith(NAME+"$"))return super.loadClass(name,resolve);
            Class<?> type=findLoadedClass(name);
            if(type==null)try(var in=getParent().getResourceAsStream(name.replace('.','/')+".class")){
                if(in==null)throw new ClassNotFoundException(name);
                byte[] bytes=in.readAllBytes();type=defineClass(name,bytes,0,bytes.length);
            }catch(IOException error){throw new ClassNotFoundException(name,error);}
            if(resolve)resolveClass(type);return type;
        }
    }
    private static final DensityFunctions.BeardifierOrMarker NO_STRUCTURES=new DensityFunctions.BeardifierOrMarker(){
        public double compute(DensityFunction.FunctionContext c){return 0;}
        public double minValue(){return 0;}
        public double maxValue(){return 0;}
    };
    private static final class TracedFactory implements PositionalRandomFactory {
        final PositionalRandomFactory delegate;final List<String> calls=new ArrayList<>();
        TracedFactory(PositionalRandomFactory delegate){this.delegate=delegate;}
        public net.minecraft.util.RandomSource at(int x,int y,int z){calls.add(x+","+y+","+z);return delegate.at(x,y,z);}
        public net.minecraft.util.RandomSource fromHashOf(String key){return delegate.fromHashOf(key);}
        public net.minecraft.util.RandomSource fromSeed(long seed){return delegate.fromSeed(seed);}
        public void parityConfigString(StringBuilder out){delegate.parityConfigString(out);}
    }
    public static void run(GameTestHelper test){
        try{
            var loader=new Originals();var old=loader.loadClass(NAME);var oldImpl=loader.loadClass(NAME+"$NoiseBasedAquifer");
            var oldPicker=loader.loadClass(NAME+"$FluidPicker");var oldStatus=loader.loadClass(NAME+"$FluidStatus");
            if(Arrays.stream(Aquifer.NoiseBasedAquifer.class.getDeclaredFields()).noneMatch(f->f.getName().contains("abto$centers"))
                ||Arrays.stream(oldImpl.getDeclaredFields()).anyMatch(f->f.getName().contains("abto$centers")))
                throw new AssertionError("original/optimized aquifer separation failed");
            var statusConstructor=oldStatus.getConstructor(int.class,BlockState.class);
            var create=old.getMethod("create",NoiseChunk.class,ChunkPos.class,NoiseRouter.class,PositionalRandomFactory.class,int.class,int.class,oldPicker);
            var compute=old.getMethod("computeSubstance",DensityFunction.FunctionContext.class,double.class);
            var shouldUpdate=old.getMethod("shouldScheduleFluidUpdate");
            long comparisons=0;int pairs=0;
            for(var settingKey:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END)){
                var settings=test.getLevel().registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(settingKey).value();
                for(long seed:new long[]{0,42,-1})for(boolean modern:new boolean[]{false,true})for(boolean custom:new boolean[]{false,true}){
                    var state=RandomState.create(settings,test.getLevel().registryAccess().lookupOrThrow(Registries.NOISE),seed);
                    for(int coordinate:new int[]{0,-1048576,29999952}){
                        var pos=new ChunkPos(coordinate>>4,-coordinate>>4);var noise=settings.noiseSettings();
                        Aquifer.FluidPicker picker=(x,y,z)->new Aquifer.FluidStatus(y<-54?-54:settings.seaLevel(),(y<-54?Blocks.LAVA:Blocks.WATER).defaultBlockState());
                        var oldFluidPicker=Proxy.newProxyInstance(loader,new Class<?>[]{oldPicker},(proxy,method,args)->{
                            if(!method.getName().equals("computeFluid"))throw new AssertionError("unexpected picker method: "+method);
                            var s=picker.computeFluid((int)args[0],(int)args[1],(int)args[2]);
                            return statusConstructor.newInstance(s.fluidLevel(),s.fluidType());
                        });
                        var chunkA=new NoiseChunk(16/noise.getCellWidth(),state,pos.getMinBlockX(),pos.getMinBlockZ(),noise,NO_STRUCTURES,settings,picker,Blender.empty());
                        var chunkB=new NoiseChunk(16/noise.getCellWidth(),state,pos.getMinBlockX(),pos.getMinBlockZ(),noise,NO_STRUCTURES,settings,picker,Blender.empty());
                        var factoryA=(modern?new XoroshiroRandomSource(seed):new LegacyRandomSource(seed)).forkPositional();
                        var factoryB=(modern?new XoroshiroRandomSource(seed):new LegacyRandomSource(seed)).forkPositional();
                        if(custom){factoryA=new TracedFactory(factoryA);factoryB=new TracedFactory(factoryB);}
                        var actual=Aquifer.create(chunkA,pos,state.router(),factoryA,noise.minY(),noise.height(),picker);
                        var expected=create.invoke(null,chunkB,pos,state.router(),factoryB,noise.minY(),noise.height(),oldFluidPicker);
                        var random=new SplittableRandom(seed^coordinate);int points=8192;
                        for(int n=0;n<points;n++){
                            int x=pos.getMinBlockX()+random.nextInt(16),z=pos.getMinBlockZ()+random.nextInt(16),y=noise.minY()+random.nextInt(noise.height());
                            var context=new DensityFunction.SinglePointContext(x,y,z);
                            double density=switch(n%8){case 0->0.0;case 1->-0.0;case 2->Double.NaN;case 3->Double.NEGATIVE_INFINITY;case 4->Double.POSITIVE_INFINITY;default->random.nextDouble(-1.5,.5);};
                            var block=compute.invoke(expected,context,density);var result=actual.computeSubstance(context,density);
                            if(block!=result||!shouldUpdate.invoke(expected).equals(actual.shouldScheduleFluidUpdate()))
                                throw new AssertionError("aquifer differs settings="+settingKey+" seed="+seed+" modern="+modern+" position="+context+" density="+density+" expected="+block+" actual="+result);
                            comparisons++;
                        }
                        if(custom&&!((TracedFactory)factoryA).calls.equals(((TracedFactory)factoryB).calls))
                            throw new AssertionError("custom RNG request order changed");
                        pairs++;
                    }
                }
            }
            System.out.println("ABTO_AQUIFER_PARITY_PASS comparisons="+comparisons+" pairs="+pairs+" original_class_files=true states_and_fluid_ticks=true");test.succeed();
        }catch(Throwable error){throw new RuntimeException("aquifer parity",error);}
    }
}
