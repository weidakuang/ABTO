package com.abto.minecraft;

import com.abto.minecraft.mixin.SectionCountAccess;
import com.abto.minecraft.mixin.PaletteWriteAccess;
import com.mojang.serialization.MapCodec;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;

public class ColumnNoiseGenerator extends WideNoiseGenerator {
    public static final MapCodec<ColumnNoiseGenerator> COLUMN_CODEC=NoiseBasedChunkGenerator.CODEC.xmap(
        generator->new ColumnNoiseGenerator(generator.getBiomeSource(),generator.generatorSettings()),generator->generator);
    public ColumnNoiseGenerator(BiomeSource biomes,Holder<NoiseGeneratorSettings> settings){super(biomes,settings);}
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return COLUMN_CODEC;}
    @Override public ChunkGeneratorStructureState createState(HolderLookup<net.minecraft.world.level.levelgen.structure.StructureSet> sets,RandomState random,long seed){
        var state=super.createState(sets,random,seed);
        if(generatorSettings().is(NoiseGeneratorSettings.OVERWORLD))((LocalRings.Scope)state).abto$enableRings();
        return state;
    }
    private volatile DecorationPlan plan;
    @Override public void applyBiomeDecoration(WorldGenLevel level,ChunkAccess chunk,StructureManager structures){
        if(!generatorSettings().is(NoiseGeneratorSettings.OVERWORLD)||SharedConstants.DEBUG_FEATURE_COUNT
                ||SharedConstants.debugVoidTerrain(chunk.getPos())){
            super.applyBiomeDecoration(level,chunk,structures);return;
        }
        var steps=((com.abto.minecraft.mixin.ChunkGeneratorAccess)(Object)this).abto$steps().get();
        var registry=level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        var current=plan;
        if(current==null||!current.matches(registry,steps))synchronized(this){
            current=plan;
            if(current==null||!current.matches(registry,steps))plan=current=new DecorationPlan(this,registry,steps);
        }
        current.apply(level,chunk,structures,this);
    }
    private static final BlockState STONE=Blocks.STONE.defaultBlockState(),SLATE=Blocks.DEEPSLATE.defaultBlockState(),
        BED=Blocks.BEDROCK.defaultBlockState(),DIRT=Blocks.DIRT.defaultBlockState(),GRASS=Blocks.GRASS_BLOCK.defaultBlockState(),
        SAND=Blocks.SAND.defaultBlockState(),SANDSTONE=Blocks.SANDSTONE.defaultBlockState(),GRAVEL=Blocks.GRAVEL.defaultBlockState(),
        SNOW=Blocks.SNOW_BLOCK.defaultBlockState(),MYCELIUM=Blocks.MYCELIUM.defaultBlockState(),PODZOL=Blocks.PODZOL.defaultBlockState();
    private static final Identifier FLOOR=Identifier.withDefaultNamespace("bedrock_floor"),DEEP=Identifier.withDefaultNamespace("deepslate");
    private static boolean extended(Holder<Biome> biome){
        return biome.is(Biomes.ERODED_BADLANDS)||biome.is(Biomes.BADLANDS)||biome.is(Biomes.WOODED_BADLANDS)
            ||biome.is(Biomes.FROZEN_OCEAN)||biome.is(Biomes.DEEP_FROZEN_OCEAN);
    }
    static BlockState surface(Holder<Biome> biome,boolean wet,int y,double noise){
        if(biome.is(Biomes.DESERT)||biome.is(Biomes.BEACH)||biome.is(Biomes.SNOWY_BEACH)
            ||biome.is(Biomes.WARM_OCEAN)||biome.is(Biomes.LUKEWARM_OCEAN)||biome.is(Biomes.DEEP_LUKEWARM_OCEAN))return SAND;
        if(wet)return y>55&&noise<0.2?DIRT:GRAVEL;
        if(biome.is(Biomes.STONY_SHORE)||biome.is(Biomes.STONY_PEAKS)||biome.is(Biomes.JAGGED_PEAKS))return STONE;
        if(biome.is(Biomes.WINDSWEPT_GRAVELLY_HILLS))return noise<0?GRAVEL:STONE;
        if(biome.is(Biomes.FROZEN_PEAKS)||biome.is(Biomes.SNOWY_SLOPES))return SNOW;
        if(biome.is(Biomes.MUSHROOM_FIELDS))return MYCELIUM;
        if((biome.is(Biomes.OLD_GROWTH_PINE_TAIGA)||biome.is(Biomes.OLD_GROWTH_SPRUCE_TAIGA))&&noise>-.2)return PODZOL;
        return GRASS;
    }
    public boolean columns(ChunkAccess chunk){
        return generatorSettings().is(NoiseGeneratorSettings.OVERWORLD)&&!SharedConstants.DEBUG_DISABLE_SURFACE
            &&!SharedConstants.DEBUG_AQUIFERS&&!SharedConstants.DEBUG_ORE_VEINS&&!SharedConstants.debugVoidTerrain(chunk.getPos())
            &&chunk.getMinY()==-64&&chunk.getMaxY()==319&&!chunk.isUpgrading();
    }
    private static final boolean VERIFY=Boolean.getBoolean("abto.auditColumnOrder");
    private static final java.util.concurrent.atomic.LongAdder verifiedRocks=new java.util.concurrent.atomic.LongAdder();
    public static long verifiedRocks(){return verifiedRocks.sum();}
    private static void verifyCounts(LevelChunkSection section,int rocks){
        var expected=section.copy();
        expected.recalcBlockCounts();
        if(((SectionCountAccess)(Object)expected).abto$nonEmpty()!=((SectionCountAccess)(Object)section).abto$nonEmpty()
                ||expected.hasFluid()!=section.hasFluid()||expected.isRandomlyTickingBlocks()!=section.isRandomlyTickingBlocks()
                ||expected.isRandomlyTickingFluids()!=section.isRandomlyTickingFluids())throw new AssertionError("V5 section counters");
        verifiedRocks.add(rocks);
    }
    private static boolean inert(BlockState state){
        return !state.isAir()&&!state.isRandomlyTicking()&&state.getFluidState().isEmpty();
    }
    private static final boolean DIRECT_ROCK=inert(STONE)&&inert(SLATE)&&inert(BED)
        &&!Boolean.getBoolean("abto.diagnosticNativeRockWrites");

    @SuppressWarnings("unchecked")
    public void fillColumns(NoiseChunk noise,ChunkAccess chunk,RandomState random){
        var cells=(AirCells)noise;var fluid=noise.aquifer();
        var bedrock=random.getOrCreateRandomFactory(FLOOR);var slate=random.getOrCreateRandomFactory(DEEP);
        int ox=chunk.getPos().getMinBlockX(),oz=chunk.getPos().getMinBlockZ();
        var point=new BlockPos.MutableBlockPos();
        var ocean=chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        var world=chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        boolean[] filled=new boolean[256];
        int remaining=256;
        cells.abto$beginVolume(getSeaLevel());
        noise.initializeForFirstCellX();
        try{
            noise.advanceCellX(0);
            for(int slab=23;slab>=0;slab--){
                noise.selectCellYZ(slab,0);
                if(cells.abto$skipAir(getSeaLevel(),15))continue;
                var section=chunk.getSection(slab);
                var states=section.getStates();
                var direct=DIRECT_ROCK&&states.bitsPerEntry()==0&&section.hasOnlyAir()
                    &&section.getBlockState(0,0,0).isAir()?(PaletteWriteAccess<BlockState>)(Object)states:null;
                int rocks=0;
                // The section starts empty. Reuse slot 1 only until another material
                // could change its palette. Visit each voxel once in the original order.
                long[] words=null;
                BlockState firstRock=null;
                var samples=cells.abto$solidSamples();
                int index=0;
                for(int dy=15;dy>=0;dy--){
                    int y=(slab-4)*16+dy;
                    for(int x=0;x<16;x++)for(int z=0;z<16;z++,index++){
                        BlockState material=samples!=null&&samples[index]>0?null:cells.abto$sample(x,dy,z);
                        if(material==null){
                            if(y==-64||y< -59&&bedrock.at(ox+x,y,oz+z).nextFloat()<1-(y+64)*.2)material=BED;
                            else if(y<=0||y<8&&slate.at(ox+x,y,oz+z).nextFloat()<1-y*.125)material=SLATE;
                            else material=STONE;
                        }else if(material.isAir())continue;
                        else if(fluid.shouldScheduleFluidUpdate()&&!material.getFluidState().isEmpty())
                            chunk.markPosForPostProcessing(point.set(ox+x,y,oz+z));
                        if(direct!=null&&(material==STONE||material==SLATE||material==BED)){
                            int slot=dy<<8|z<<4|x;
                            if(words!=null&&material==firstRock){
                                words[slot>>>4]|=1L<<((slot&15)<<2);
                            }else{
                                direct.abto$store(slot,material);
                                if(rocks==0){
                                    firstRock=material;
                                    words=CanonicalSectionEncoding.rockStorage(states,material);
                                }else words=null;
                            }
                            rocks++;
                        }else{
                            words=null;
                            section.setBlockState(x,dy,z,material,false);
                        }
                        if(remaining>0&&!filled[x*16+z]){
                            world.update(x,y,z,material);
                            if(ocean.update(x,y,z,material)){filled[x*16+z]=true;remaining--;}
                        }
                    }
                }
                if(rocks>0){
                    var counts=(SectionCountAccess)(Object)section;
                    counts.abto$nonEmpty((short)(counts.abto$nonEmpty()+rocks));
                    if(VERIFY)verifyCounts(section,rocks);
                }
            }
            noise.swapSlices();
        }finally{noise.stopInterpolation();}
    }
    @Override public void buildSurface(WorldGenRegion region,StructureManager structures,RandomState random,ChunkAccess chunk){
        if(!columns(chunk)){
            super.buildSurface(region,structures,random,chunk);return;
        }
        int ox=chunk.getPos().getMinBlockX(),oz=chunk.getPos().getMinBlockZ();
        var samples=new BlockState[256];var depths=new int[256];
        var manager=region.getBiomeManager();
        var pos=new BlockPos.MutableBlockPos();
        var surfaceNoise=random.getOrCreateNoise(Noises.SURFACE);
        for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            int y=chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,x,z);
            int high=chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG,x,z);
            var biome=manager.getBiome(pos.set(ox+x,high+1,oz+z));
            if(extended(biome)){super.buildSurface(region,structures,random,chunk);return;}
            double n=surfaceNoise.getValue(ox+x,0,oz+z);
            samples[z*16+x]=surface(biome,y<high,y,n);
            depths[z*16+x]=Math.clamp((int)(n*2.75+3.0),1,7);
        }
        var sections=chunk.getSections();
        for(var section:sections)section.acquire();
        try{
            for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                int i=z*16+x,top=chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,x,z);
                var cap=samples[i];
                if(cap==STONE)continue;
                var below=cap==SAND||cap==GRAVEL||cap==SNOW?cap:DIRT;
                int depth=depths[i],limit=cap==SAND?depth+3:depth;
                for(int n=0;n<=limit&&top-n>=0;n++){
                    int y=top-n;
                    var section=sections[chunk.getSectionIndex(y)];
                    if(section.getBlockState(x,y&15,z)!=STONE)break;
                    section.setBlockState(x,y&15,z,n==0?cap:n<=depth?below:SANDSTONE,false);
                }
            }
        }finally{for(var section:sections)section.release();}
    }
}
