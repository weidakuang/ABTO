package com.abto.minecraft;

import com.abto.minecraft.mixin.BeardifierAccess;
import java.util.*;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;

public final class PieceField extends Beardifier {
    private final List<Rigid> boxes;
    private final List<JigsawJunction> joins;
    private final BoundingBox bounds;
    private final int x0,z0;
    private int y0;
    private double[] values;
    private boolean active;

    public PieceField(ChunkPos pos,BeardifierAccess source){
        super(source.abto$pieces(),source.abto$joins(),source.abto$bounds());
        boxes=source.abto$pieces();joins=source.abto$joins();bounds=source.abto$bounds();
        x0=pos.getMinBlockX();z0=pos.getMinBlockZ();
    }
    public void prepare(int bottom){
        y0=bottom;active=true;
        if(bounds==null||bottom>bounds.maxY()||bottom+15<bounds.minY())return;
        for(var piece:boxes){
            var box=piece.box();var mode=piece.terrainAdjustment();
            if(mode==TerrainAdjustment.NONE)continue;
            boolean wrap=mode==TerrainAdjustment.ENCAPSULATE;
            int ground=box.minY()+piece.groundLevelDelta();
            int low=wrap?box.minY():ground;
            int high=wrap||mode==TerrainAdjustment.BEARD_BOX?box.maxY():ground;
            int minY=Math.max(bottom,Math.max(bounds.minY(),low-12));
            int maxY=Math.min(bottom+15,Math.min(bounds.maxY(),high+11));
            if(minY>maxY)continue;
            int radius=mode==TerrainAdjustment.BURY?5:11;
            int firstX=Math.max(x0,box.minX()-radius),lastX=Math.min(x0+15,box.maxX()+radius);
            int firstZ=Math.max(z0,box.minZ()-radius),lastZ=Math.min(z0+15,box.maxZ()+radius);
            if(firstX>lastX||firstZ>lastZ)continue;
            if(values==null)values=new double[4096];
            for(int x=firstX;x<=lastX;x++)for(int z=firstZ;z<=lastZ;z++){
                int dx=distance(x,box.minX(),box.maxX()),dz=distance(z,box.minZ(),box.maxZ());
                int index=((x-x0)*16+z-z0)*16+minY-bottom;
                for(int y=minY;y<=maxY;y++){
                    int rel=y-ground;
                    values[index++]+=switch(mode){
                        case BURY -> bury(dx,rel*.5,dz);
                        case ENCAPSULATE -> bury(dx*.5,distance(y,low,high)*.5,dz*.5)*.8;
                        case BEARD_THIN -> getBeardContribution(dx,rel,dz,rel)*.8;
                        case BEARD_BOX -> getBeardContribution(dx,distance(y,ground,high),dz,rel)*.8;
                        case NONE -> 0;
                    };
                }
            }
        }
        for(var joint:joins){
            int cx=joint.getSourceX(),cy=joint.getSourceGroundY(),cz=joint.getSourceZ();
            int first=Math.max(bottom,cy-12),last=Math.min(bottom+15,cy+11);
            if(first>last)continue;
            if(values==null)values=new double[4096];
            for(int x=Math.max(cx-12,x0);x<=Math.min(cx+11,x0+15);x++)
                for(int z=Math.max(cz-12,z0);z<=Math.min(cz+11,z0+15);z++){
                    int index=((x-x0)*16+z-z0)*16+first-bottom;
                    for(int y=first;y<=last;y++)values[index++]+=getBeardContribution(x-cx,y-cy,z-cz,y-cy)*.4;
                }
        }
    }
    public double adjustment(int x,int y,int z){return values==null?0:values[(x*16+z)*16+y];}
    public void release(){active=false;values=null;}
    private static int distance(int p,int lo,int hi){return Math.max(0,Math.max(lo-p,p-hi));}
    private static double bury(double x,double y,double z){return Mth.clampedMap(Mth.length(x,y,z),0,6,1,0);}
    @Override public double compute(DensityFunction.FunctionContext point){
        if(!active)return super.compute(point);
        int x=point.blockX()-x0,y=point.blockY()-y0,z=point.blockZ()-z0;
        if(((x|y|z)&~15)!=0)return super.compute(point);
        return values==null?0:values[(x*16+z)*16+y];
    }
}
