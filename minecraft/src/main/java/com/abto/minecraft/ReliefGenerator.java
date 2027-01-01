package com.abto.minecraft;

import com.abto.core.ReliefTerrain;
import com.mojang.serialization.MapCodec;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;

/** New-world V6 Overworld only. The existing V5 generator is still used for other dimensions. */
public final class ReliefGenerator extends ColumnNoiseGenerator {
    public static final MapCodec<ReliefGenerator> RELIEF_CODEC=NoiseBasedChunkGenerator.CODEC.xmap(
        g->new ReliefGenerator(g.getBiomeSource(),g.generatorSettings()),g->g);
    public ReliefGenerator(BiomeSource source,Holder<NoiseGeneratorSettings> settings){super(source,settings);}
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return RELIEF_CODEC;}

    private static final Identifier TERRAIN=Identifier.fromNamespaceAndPath("abto","relief_v6");
    private static final BlockState STONE=Blocks.STONE.defaultBlockState(),SLATE=Blocks.DEEPSLATE.defaultBlockState(),
        BED=Blocks.BEDROCK.defaultBlockState(),DIRT=Blocks.DIRT.defaultBlockState(),SAND=Blocks.SAND.defaultBlockState(),
        WATER=Blocks.WATER.defaultBlockState(),AIR=Blocks.AIR.defaultBlockState(),LAVA=Blocks.LAVA.defaultBlockState(),
        SANDSTONE=Blocks.SANDSTONE.defaultBlockState(),GRAVEL=Blocks.GRAVEL.defaultBlockState(),SNOW=Blocks.SNOW_BLOCK.defaultBlockState(),
        RED_SAND=Blocks.RED_SAND.defaultBlockState(),CLAY=Blocks.TERRACOTTA.defaultBlockState();

    private record Field(RandomState random,ReliefTerrain terrain,ReliefTerrain.Depth depth){}
    private volatile Field field;
    private Field field(RandomState random) {
        var f=field;
        if(f!=null&&f.random==random)return f;
        long seed=random.getOrCreateRandomFactory(TERRAIN).at(0,0,0).nextLong();
        var depth=random.router().depth();
        field=f=new Field(random,new ReliefTerrain(seed),(x,z)->depth.compute(new DensityFunction.SinglePointContext(x,64,z)));
        return f;
    }
    private boolean supports(LevelHeightAccessor level){
        return generatorSettings().is(NoiseGeneratorSettings.OVERWORLD)&&level.getMinY()==-64&&level.getMaxY()==319;
    }
    @Override public CompletableFuture<ChunkAccess> createBiomes(RandomState random,Blender blender,StructureManager structures,ChunkAccess chunk) {
        if(!supports(chunk)||chunk.isUpgrading())return super.createBiomes(random,blender,structures,chunk);
        @SuppressWarnings("unchecked") var values=(Holder<Biome>[])new Holder<?>[64];
        chunk.fillBiomesFromNoise((x,y,z,sampler)->{
            int band=y<0?0:y<12?1:y<24?2:3;
            int key=band*16+(z&3)*4+(x&3);
            if(values[key]==null)values[key]=getBiomeSource().getNoiseBiome(x,switch(band){
                case 0 -> -6;
                case 1 -> 6;
                case 2 -> 17;
                default -> 32;
            },z,sampler);
            return values[key];
        },random.sampler());
        return CompletableFuture.completedFuture(chunk);
    }

    private static int ground(int height,int[] gaps,int n){
        return n>0&&gaps[n-1]==height?gaps[n-2]-1:height;
    }
    @Override public int getBaseHeight(int x,int z,Heightmap.Types type,LevelHeightAccessor world,RandomState random) {
        if(!supports(world))return super.getBaseHeight(x,z,type,world,random);
        var f=field(random);int y=f.terrain.height(f.depth,x,z);
        int[] gaps=new int[8];
        int h=ground(y,gaps,f.terrain.openings(x,z,y,gaps));
        return (y<62&&type.isOpaque().test(WATER)?62:h)+1;
    }
    private static void column(ReliefTerrain land,int x,int z,int y,int[] gaps,int count,BlockState[] states){
        int bed=land.floor(x,z)+65,slate=land.slate(x,z)+65;
        Arrays.fill(states,0,bed,BED);
        Arrays.fill(states,bed,slate,SLATE);
        Arrays.fill(states,slate,y+65,STONE);
        for(int i=0;i<count;i+=2){
            int a=gaps[i]+64,b=gaps[i+1]+65;
            if(a<11)Arrays.fill(states,a,Math.min(11,b),LAVA);
            if(b>11)Arrays.fill(states,Math.max(a,11),b,AIR);
        }
        if(y<62)Arrays.fill(states,y+65,127,WATER);
    }
    @Override public NoiseColumn getBaseColumn(int x,int z,LevelHeightAccessor world,RandomState random){
        if(!supports(world))return super.getBaseColumn(x,z,world,random);
        var f=field(random);
        int y=f.terrain.height(f.depth,x,z);
        var result=new BlockState[384];Arrays.fill(result,AIR);
        var gaps=new int[8];
        column(f.terrain,x,z,y,gaps,f.terrain.openings(x,z,y,gaps),result);
        return new NoiseColumn(-64,result);
    }
    private static BlockState cover(Holder<Biome> biome,int y,double n){
        if(biome.is(Biomes.ERODED_BADLANDS)||biome.is(Biomes.BADLANDS)||biome.is(Biomes.WOODED_BADLANDS))
            return y<62?GRAVEL:y<72||n>0?RED_SAND:CLAY;
        if(biome.is(Biomes.FROZEN_OCEAN)||biome.is(Biomes.DEEP_FROZEN_OCEAN))return y>=62?SNOW:GRAVEL;
        return surface(biome,y<62,y,n);
    }
    private static final boolean TILED=!Boolean.getBoolean("abto.scalarRelief");
    private static final ThreadLocal<ReliefTerrain.Tile> TILE=ThreadLocal.withInitial(ReliefTerrain.Tile::new);
    private static final boolean BULK_ROCK=!Boolean.getBoolean("abto.diagnosticNativeRockWrites")
        &&inert(STONE)&&inert(SLATE);
    private static boolean inert(BlockState state){
        return !state.isAir()&&!state.isRandomlyTicking()&&state.getFluidState().isEmpty();
    }

    /** No global palette IDs. Each pointer is valid only for this owned, initially empty section. */
    private static final class RockWriter {
        final LevelChunkSection section;
        final BlockState primary;
        int count;
        long[] words;
        boolean first;
        RockWriter(LevelChunkSection section,int y){
            this.section=section;
            primary=y<4?SLATE:STONE;
            first=BULK_ROCK&&section.hasOnlyAir()&&section.getStates().bitsPerEntry()==0
                &&section.getBlockState(0,0,0).isAir();
        }
        void write(int x,int z,int start,int limit,BlockState[] states){
            int shift=x*4;
            long bit=1L<<shift;
            for(int i=start;i<limit;i++){
                var state=states[i];
                if(state==AIR)continue;
                if(words!=null&&state==primary){
                    words[((i&15)<<4)+z]|=bit;
                    count++;
                    continue;
                }
                section.setBlockState(x,i&15,z,state,false);
                if(first){
                    first=false;
                    if(state==primary)words=CanonicalSectionEncoding.rockStorage(section.getStates(),state);
                }else if(words!=null&&section.getStates().bitsPerEntry()!=4)words=null;
            }
        }
        void finish(){
            if(count==0)return;
            var counts=(com.abto.minecraft.mixin.SectionCountAccess)(Object)section;
            counts.abto$nonEmpty((short)(counts.abto$nonEmpty()+count));
        }
    }

    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender,RandomState random,StructureManager structures,ChunkAccess chunk) {
        if(!supports(chunk)||chunk.isUpgrading())return super.fillFromNoise(blender,random,structures,chunk);
        var f=field(random);
        int ox=chunk.getPos().getMinBlockX(),oz=chunk.getPos().getMinBlockZ();
        var height=f.terrain.heights(f.depth,ox,oz);
        var ocean=chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        var world=chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        var sections=chunk.getSections();
        var states=new BlockState[384];
        var gaps=new int[8];
        int acquired=0;
        var tile=TILED?TILE.get():null;
        try{
            if(tile!=null){
                TILE.remove();
                tile.prepare(f.terrain,ox,oz);
            }
            var writers=new RockWriter[sections.length];
            for(int i=0;i<sections.length;i++){
                sections[i].acquire();acquired++;
                writers[i]=new RockWriter(sections[i],i);
            }
            for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                int u=ox+x,v=oz+z,y=height[z*16+x];
                int count=tile==null?f.terrain.openings(u,v,y,gaps):tile.openings(z*16+x,y,gaps);
                column(f.terrain,u,v,y,gaps,count,states);
                int h=ground(y,gaps,count);
                double soil=tile==null?f.terrain.soil(u,v):tile.soil(z*16+x);
                var cover=cover(chunk.getNoiseBiome(u>>2,Math.max(62,h)>>2,v>>2),h,soil);
                var sub=cover==SAND||cover==GRAVEL||cover==SNOW?cover:cover==RED_SAND||cover==CLAY?CLAY:DIRT;
                int depth=Math.clamp((int)(soil*2.75+3.0),1,7);
                if(cover!=STONE)for(int i=0;i<=depth+(cover==SAND?3:0)&&h-i>=0;i++){
                    int k=h+64-i;
                    if(states[k]!=STONE)break;
                    states[k]=i==0?cover:i>depth?SANDSTONE:sub;
                }
                int high=y<62?62:h;
                world.update(x,high,z,states[high+64]);
                ocean.update(x,h,z,states[h+64]);
                int end=high+65;
                for(int k=0;k<end;k+=16)writers[k>>4].write(x,z,k,Math.min(k+16,end),states);
            }
            for(var writer:writers)writer.finish();
        }finally{
            if(tile!=null)TILE.set(tile);
            for(int i=acquired-1;i>=0;i--)sections[i].release();
        }
        return CompletableFuture.completedFuture(chunk);
    }
    @Override public void buildSurface(WorldGenRegion region,StructureManager structures,RandomState random,ChunkAccess chunk) {
        if(!supports(chunk)||chunk.isUpgrading())super.buildSurface(region,structures,random,chunk);
    }
    @Override public void applyCarvers(WorldGenRegion region,long seed,RandomState random,BiomeManager biomes,StructureManager structures,ChunkAccess chunk){
        if(!supports(chunk)||chunk.isUpgrading())super.applyCarvers(region,seed,random,biomes,structures,chunk);
    }
}
