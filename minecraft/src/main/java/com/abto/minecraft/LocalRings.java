package com.abto.minecraft;

import java.util.*;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;

public final class LocalRings extends AbstractList<ChunkPos> implements RandomAccess {
    public interface Scope { void abto$enableRings(); }
    private final BiomeSource biomes;
    private final RandomState state;
    private final ConcentricRingsStructurePlacement placement;
    private final Search[] searches;

    private final class Search {
        final int x,z;
        final RandomSource sample;
        private volatile ChunkPos result;
        Search(int x,int z,RandomSource sample){this.x=x;this.z=z;this.sample=sample;}
        ChunkPos resolve(){
            var ready=result;
            if(ready!=null)return ready;
            synchronized(this){
                if(result==null){
                    var found=biomes.findBiomeHorizontal(SectionPos.sectionToBlockCoord(x,8),0,
                        SectionPos.sectionToBlockCoord(z,8),112,placement.preferredBiomes()::contains,sample,state.sampler());
                    result=found==null?new ChunkPos(x,z):ChunkPos.containing(found.getFirst());
                }
                return result;
            }
        }
    }
    public LocalRings(long seed,BiomeSource biomes,RandomState state,ConcentricRingsStructurePlacement placement){
        this.biomes=biomes;this.state=state;this.placement=placement;
        int count=placement.count(),distance=placement.distance(),spread=placement.spread();
        searches=new Search[count];
        var random=RandomSource.create(seed);
        double angle=random.nextDouble()*Math.PI*2;
        int ring=0,slot=0;
        for(int i=0;i<count;i++){
            double radius=4*distance+distance*ring*6+(random.nextDouble()-.5)*(distance*2.5);
            searches[i]=new Search((int)Math.round(Math.cos(angle)*radius),(int)Math.round(Math.sin(angle)*radius),random.fork());
            angle+=(Math.PI*2)/spread;
            if(++slot==spread){
                slot=0;ring++;
                spread=Math.min(spread+2*spread/(ring+1),count-i);
                angle+=random.nextDouble()*Math.PI*2;
            }
        }
    }
    @Override public int size(){return searches.length;}
    @Override public ChunkPos get(int index){return searches[index].resolve();}
    @Override public boolean contains(Object value){
        if(!(value instanceof ChunkPos pos))return false;
        for(var search:searches){
            if(Math.abs((long)search.x-pos.x())<=7&&Math.abs((long)search.z-pos.z())<=7&&pos.equals(search.resolve()))return true;
        }
        return false;
    }
}
