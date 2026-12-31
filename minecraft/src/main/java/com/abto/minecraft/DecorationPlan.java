package com.abto.minecraft;

import com.abto.minecraft.mixin.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.placement.*;
import net.minecraft.world.level.levelgen.structure.*;

final class DecorationPlan {
    private final Registry<Structure> registry;
    private final List<FeatureSorter.StepFeatureData> steps;
    private final List<List<Structure>> structures=new ArrayList<>();
    private final Map<Holder<Biome>,BitSet[]> selected=new IdentityHashMap<>();

    DecorationPlan(ChunkGenerator generator,Registry<Structure> registry,List<FeatureSorter.StepFeatureData> steps){
        this.registry=registry;this.steps=steps;
        int count=Math.max(steps.size(),GenerationStep.Decoration.values().length);
        for(int i=0;i<count;i++)structures.add(new ArrayList<>());
        for(var structure:registry)structures.get(structure.step().ordinal()).add(structure);
        for(var biome:generator.getBiomeSource().possibleBiomes()){
            var features=generator.getBiomeGenerationSettings(biome).features();
            var mask=new BitSet[Math.min(features.size(),steps.size())];
            for(int i=0;i<mask.length;i++){
                var indices=steps.get(i).indexMapping();
                mask[i]=new BitSet();
                for(var entry:features.get(i))mask[i].set(indices.applyAsInt(entry.value()));
            }
            selected.put(biome,mask);
        }
    }
    boolean matches(Registry<Structure> registry,List<FeatureSorter.StepFeatureData> steps){
        return this.registry==registry&&this.steps==steps;
    }
    void apply(WorldGenLevel level,ChunkAccess chunk,StructureManager manager,ChunkGenerator generator){
        var center=chunk.getPos();
        var section=SectionPos.of(center,level.getMinSectionY());
        var origin=section.origin();
        var random=new WorldgenRandom(new XoroshiroRandomSource(0));
        long seed=random.setDecorationSeed(level.getSeed(),origin.getX(),origin.getZ());
        Set<Holder<Biome>> biomes=Collections.newSetFromMap(new IdentityHashMap<>());
        for(int z=center.z()-1;z<=center.z()+1;z++)for(int x=center.x()-1;x<=center.x()+1;x++){
            for(var part:level.getChunk(x,z).getSections()){
                var palette=part.getBiomes();
                if(palette.bitsPerEntry()==0)biomes.add(palette.get(0,0,0));
                else palette.getAll(biomes::add);
            }
        }
        var combined=new BitSet[steps.size()];
        var universal=new BitSet[steps.size()];
        for(int i=0;i<combined.length;i++){
            combined[i]=new BitSet();
            universal[i]=new BitSet();
            universal[i].set(0,steps.get(i).features().size());
        }
        for(var biome:biomes){
            var mask=selected.get(biome);
            for(int i=0;i<steps.size();i++){
                if(mask==null||i>=mask.length)universal[i].clear();
                else{combined[i].or(mask[i]);universal[i].and(mask[i]);}
            }
        }
        var limits=chunk.getHeightAccessorForGeneration();
        var area=new BoundingBox(origin.getX(),limits.getMinY()+1,origin.getZ(),origin.getX()+15,limits.getMaxY(),origin.getZ()+15);
        try{
            for(int step=0;step<structures.size();step++){
                if(manager.shouldGenerateStructures()){
                    var entries=structures.get(step);
                    for(int index=0;index<entries.size();index++){
                        var structure=entries.get(index);
                        var refs=chunk.getReferencesForStructure(structure);
                        if(refs.isEmpty())continue;
                        random.setFeatureSeed(seed,index,step);
                        level.setCurrentlyGenerating(structure::toString);
                        for(var start:manager.startsForStructure(section,structure))
                            start.placeInChunk(level,manager,generator,random,area,center);
                    }
                }
                if(step>=steps.size())continue;
                var mask=combined[step];var features=steps.get(step).features();
                for(int index=mask.nextSetBit(0);index>=0;index=mask.nextSetBit(index+1)){
                    var feature=features.get(index);
                    random.setFeatureSeed(seed,index,step);
                    level.setCurrentlyGenerating(feature::toString);
                    var context=new PlacementContext(level,generator,Optional.of(feature));
                    place(context,feature,random,origin,0,universal[step].get(index)?origin:null);
                }
            }
        }finally{level.setCurrentlyGenerating(null);}
    }
    private static void place(PlacementContext context,PlacedFeature feature,RandomSource random,BlockPos pos,int cursor,BlockPos unrestricted){
        var modifiers=feature.placement();
        while(cursor<modifiers.size()){
            var modifier=modifiers.get(cursor++);
            if(unrestricted!=null&&modifier==BiomeFilter.biome()
                    &&(pos.getX()&~15)==unrestricted.getX()&&(pos.getZ()&~15)==unrestricted.getZ())continue;
            if(modifier instanceof PlacementFilterAccess filter){
                if(!filter.abto$allows(context,random,pos))return;
            }else if(modifier instanceof RepeatingPlacementAccess repeat){
                int count=repeat.abto$count(random,pos);
                for(int i=0;i<count;i++)place(context,feature,random,pos,cursor,unrestricted);
                return;
            }else if(modifier==InSquarePlacement.spread()){
                pos=new BlockPos(pos.getX()+random.nextInt(16),pos.getY(),pos.getZ()+random.nextInt(16));
            }else if(modifier instanceof HeightRangePlacementAccess range){
                pos=pos.atY(range.abto$height().sample(random,context));
            }else if(modifier instanceof HeightmapPlacementAccess map){
                int height=context.getHeight(map.abto$map(),pos.getX(),pos.getZ());
                if(height<=context.getMinY())return;
                pos=new BlockPos(pos.getX(),height,pos.getZ());
            }else{
                int next=cursor;
                try(var stream=modifier.getPositions(context,random,pos)){
                    stream.sequential().forEach(child->place(context,feature,random,child,next,unrestricted));
                }
                return;
            }
        }
        feature.feature().value().place(context.getLevel(),context.generator(),random,pos);
    }
}
