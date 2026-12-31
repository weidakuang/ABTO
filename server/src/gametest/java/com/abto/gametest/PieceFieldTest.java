package com.abto.gametest;

import com.abto.minecraft.PieceField;
import com.abto.minecraft.mixin.BeardifierAccess;
import java.util.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pools.*;

final class PieceFieldTest {
    static void compare(){
        var pieces=new ArrayList<Beardifier.Rigid>();
        var joins=new ArrayList<JigsawJunction>();
        var random=new Random(31058);
        for(var mode:TerrainAdjustment.values())for(int i=0;i<6;i++){
            int x=random.nextInt(38)-28,z=random.nextInt(38)-20,y=random.nextInt(60)-8;
            pieces.add(new Beardifier.Rigid(new BoundingBox(x,y,z,x+5,y+9,z+5),mode,i-3));
            joins.add(new JigsawJunction(x,y,z,2,StructureTemplatePool.Projection.RIGID));
        }
        var nativeField=new Beardifier(pieces,joins,new BoundingBox(-60,-32,-60,60,96,60));
        int matched=0;
        for(int cx=-2;cx<=1;cx++)for(int cz=-2;cz<=1;cz++){
            var pos=new ChunkPos(cx,cz);
            var sparse=new PieceField(pos,(BeardifierAccess)nativeField);
            for(int base=-48;base<96;base+=16){
                sparse.prepare(base);
                try{
                    for(int x=0;x<16;x++)for(int z=0;z<16;z++)for(int y=0;y<16;y++){
                        var point=new DensityFunction.SinglePointContext(pos.getMinBlockX()+x,base+y,pos.getMinBlockZ()+z);
                        if(Double.doubleToRawLongBits(nativeField.compute(point))!=Double.doubleToRawLongBits(sparse.compute(point)))
                            throw new AssertionError("terrain adjustment mismatch at "+point);
                        matched++;
                    }
                }finally{sparse.release();}
            }
        }
        System.out.println("ABTO_PIECES_BITWISE points="+matched);
    }
}
