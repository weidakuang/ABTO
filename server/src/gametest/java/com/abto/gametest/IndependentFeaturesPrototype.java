package com.abto.gametest;

import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Experimental new rules, test-only. No decorated neighbor reads or production world changes. */
final class IndependentFeaturesPrototype {
    interface Base {
        BlockState get(int x,int y,int z);
        int minY(); int maxY();
    }
    record Write(BlockState state,int kind,int sourceX,int sourceZ,int feature) {}
    static final Comparator<Write> ORDER=Comparator.comparingInt(Write::kind)
        .thenComparingInt(Write::sourceX).thenComparingInt(Write::sourceZ).thenComparingInt(Write::feature);
    static Write winner(Write a,Write b){return ORDER.compare(a,b)>=0?a:b;}
    static Map<BlockPos,Write> target(Base base,long seed,int x,int z){
        var result=new HashMap<BlockPos,Write>();
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)source(base,seed,x+dx,z+dz,(p,w)->{
            if(Math.floorDiv(p.getX(),16)==x&&Math.floorDiv(p.getZ(),16)==z)result.merge(p,w,IndependentFeaturesPrototype::winner);
        });
        return Map.copyOf(result);
    }
    /** Each source writes at most two trees and sixteen ores, extending at most two blocks. */
    static void source(Base base,long seed,int cx,int cz,BiConsumer<BlockPos,Write> emit){
        for(int feature=0;feature<2;feature++){
            long random=mix(seed^mix(cx)^Long.rotateLeft(mix(cz),29)^mix(feature));
            int start=(int)random&63;
            for(int search=0;search<64;search++){
                int edge=(start+search)&63;
                int lx=edge<16?edge:edge<32?15:edge<48?47-edge:0;
                int lz=edge<16?0:edge<32?edge-16:edge<48?15:63-edge;
                int x=cx*16+lx,z=cz*16+lz,ground=base.maxY()-1;
                while(ground>base.minY()&&base.get(x,ground,z).isAir())ground--;
                var soil=base.get(x,ground,z);
                if(!soil.is(Blocks.GRASS_BLOCK)&&!soil.is(Blocks.DIRT))continue;
                int height=4+(int)((random>>>8)%3),top=ground+height;
                if(top+1>=base.maxY())continue;
                for(int y=ground+1;y<=top;y++)emit.accept(new BlockPos(x,y,z),new Write(Blocks.OAK_LOG.defaultBlockState(),2,cx,cz,feature));
                for(int y=top-2;y<=top+1;y++)for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
                    if(y==top+1&&(Math.abs(dx)>1||Math.abs(dz)>1))continue;
                    if(Math.abs(dx)==2&&Math.abs(dz)==2)continue;
                    emit.accept(new BlockPos(x+dx,y,z+dz),new Write(Blocks.OAK_LEAVES.defaultBlockState(),1,cx,cz,feature));
                }
                break;
            }
        }
        for(int feature=0;feature<16;feature++){
            long random=mix(seed^mix(cx)^Long.rotateLeft(mix(cz),29)^mix(feature+256));
            int x=cx*16+((int)random&15),z=cz*16+((int)(random>>>8)&15);
            int y=base.minY()+(int)((random>>>16)%(base.maxY()-base.minY()));
            if(base.get(x,y,z).is(Blocks.STONE))emit.accept(new BlockPos(x,y,z),new Write(Blocks.IRON_ORE.defaultBlockState(),0,cx,cz,feature));
        }
    }
    static BlockState apply(Base base,BlockPos p,Write write){
        var old=base.get(p.getX(),p.getY(),p.getZ());
        return write.kind==0?old.is(Blocks.STONE)?write.state:old:old.isAir()?write.state:old;
    }
    private static long mix(long value){value=(value^(value>>>30))*0xbf58476d1ce4e5b9L;value=(value^(value>>>27))*0x94d049bb133111ebL;return value^(value>>>31);}
}
