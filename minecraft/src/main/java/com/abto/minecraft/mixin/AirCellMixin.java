package com.abto.minecraft.mixin;

import com.abto.minecraft.AirCells;
import net.minecraft.world.level.levelgen.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(NoiseChunk.class)
public abstract class AirCellMixin implements AirCells {
    @Shadow @Final private DensityFunction fullNoiseDensity;
    @Shadow @Final private Aquifer aquifer;
    @Shadow @Final private int cellWidth,cellHeight;
    @Shadow private int cellStartBlockX,cellStartBlockZ,cellStartBlockY,inCellY,inCellX,inCellZ;
    @Shadow private long interpolationCounter;

    @Override public boolean abto$skipAir(int sea,int lastY){
        abto$lazy=true;abto$sea=sea;
        if(lastY!=cellHeight-1||cellStartBlockY<sea||!(aquifer instanceof AirCells.Fluid water)
                ||cellStartBlockY<=water.abto$sampleCeiling()||!(fullNoiseDensity instanceof CellDensityAccess cell))return false;
        double[] values=cell.abto$densities();
        if(values.length!=cellWidth*cellWidth*cellHeight)return false;
        if(!abto$empty)for(double sample:values)if(!(sample<=0.0))return false;
        interpolationCounter+=values.length;
        inCellX=inCellZ=cellWidth-1;inCellY=0;
        water.abto$clearSchedule();
        return true;
    }

    @Shadow protected abstract net.minecraft.world.level.block.state.BlockState getInterpolatedState();
    @Unique private AirCells.UpperBound abto$vein;
    @Redirect(method="<init>",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseRouter;veinToggle()Lnet/minecraft/world/level/levelgen/DensityFunction;"),require=1,allow=1)
    private DensityFunction abto$veinBound(NoiseRouter router){
        var toggle=router.veinToggle();
        if(toggle instanceof AirCells.UpperBound bound)abto$vein=bound;
        return toggle;
    }
    @Override public double[] abto$solidSamples(){
        if(!(fullNoiseDensity instanceof CellDensityAccess cell)||!(aquifer instanceof AirCells.Fluid))return null;
        if(cellStartBlockY<=50&&(abto$vein==null||!abto$vein.abto$weakVein()))return null;
        return cell.abto$densities();
    }
    @Override public net.minecraft.world.level.block.state.BlockState abto$sample(int x,int y,int z){
        inCellX=x;inCellY=y;inCellZ=z;interpolationCounter++;
        return getInterpolatedState();
    }
    @Unique private boolean abto$column;
    @Unique private int abto$offset;
    @Override public void abto$singleColumn(int x,int z){
        if(cellWidth==16&&cellHeight==16&&cellCaches.size()==1&&cellCaches.getFirst()==fullNoiseDensity){
            abto$column=true;abto$offset=(x&15)*16+(z&15);
        }
    }
    @Unique private DensityFunction abto$router;
    @Unique private com.abto.minecraft.SectionKernel abto$kernel;
    @Override public void abto$beginVolume(int sea){
        abto$lazy=true;abto$sea=sea;
        if(cellWidth==16&&cellHeight==16&&cellCaches.size()==1&&cellCaches.getFirst()==fullNoiseDensity
                &&(beardifier==Beardifier.EMPTY||beardifier instanceof com.abto.minecraft.PieceField))
            abto$kernel=com.abto.minecraft.SectionKernel.bind(abto$router);
    }
    @Unique private boolean abto$lazy;
    @Override public boolean abto$lazy(){return abto$lazy;}
    @Override public void abto$y(int position,double fraction){
        if(abto$lazy)inCellY=position-cellStartBlockY;else ((NoiseChunk)(Object)this).updateForY(position,fraction);
    }
    @Override public void abto$x(int position,double fraction){
        if(abto$lazy)inCellX=position-cellStartBlockX;else ((NoiseChunk)(Object)this).updateForX(position,fraction);
    }
    @Override public void abto$z(int position,double fraction){
        if(abto$lazy){inCellZ=position-cellStartBlockZ;interpolationCounter++;}
        else ((NoiseChunk)(Object)this).updateForZ(position,fraction);
    }
    @org.spongepowered.asm.mixin.injection.Inject(method="stopInterpolation",at=@org.spongepowered.asm.mixin.injection.At("HEAD"))
    private void abto$reset(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){abto$lazy=false;abto$kernel=null;abto$router=null;}


    @Shadow @Final private DensityFunctions.BeardifierOrMarker beardifier;
    @Shadow @Final private java.util.List<?> cellCaches;
    @Unique private int abto$sea;
    @Unique private boolean abto$empty;
    @Unique private AirCells.UpperBound abto$upper;
    @Redirect(method="<init>",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseRouter;finalDensity()Lnet/minecraft/world/level/levelgen/DensityFunction;"),require=1,allow=1)
    private DensityFunction abto$bound(NoiseRouter router){
        var density=router.finalDensity();
        if(cellWidth==16&&cellHeight==16)abto$router=density;
        if(density instanceof DensityFunctions.TwoArgumentSimpleFunction binary&&binary.type().name().equals("MIN")
                &&binary.argument1() instanceof NoiseMapAccess map&&map.abto$input() instanceof AirCells.UpperBound bound
                &&binary.argument1().equals(map.abto$input().squeeze()))abto$upper=bound;
        return density;
    }

    @Redirect(method="selectCellYZ",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/DensityFunction;fillArray([DLnet/minecraft/world/level/levelgen/DensityFunction$ContextProvider;)V"),require=1,allow=1)
    private void abto$fill(DensityFunction filler,double[] values,DensityFunction.ContextProvider provider){
        if(abto$column&&values.length==4096){
            var cell=(NoiseChunk)(Object)this;
            for(int index=abto$offset;index<4096;index+=256){
                interpolationCounter++;
                values[index]=filler.compute(cell.forIndex(index));
            }
            return;
        }
        abto$empty=abto$lazy&&abto$upper!=null&&cellStartBlockY>=abto$sea
                &&aquifer instanceof AirCells.Fluid fluid&&cellStartBlockY>fluid.abto$sampleCeiling()
                &&cellCaches.size()==1&&cellCaches.getFirst()==fullNoiseDensity
                &&beardifier==Beardifier.EMPTY&&abto$upper.abto$negative();
        if(abto$empty)java.util.Arrays.fill(values,0.0);
        else if(abto$kernel!=null){
            if(beardifier instanceof com.abto.minecraft.PieceField field){
                try{field.prepare(cellStartBlockY);abto$kernel.fill(values,field,filler,provider);}
                finally{field.release();}
            }else abto$kernel.fill(values,null,filler,provider);
        }else if(beardifier instanceof com.abto.minecraft.PieceField field){
            try{field.prepare(cellStartBlockY);filler.fillArray(values,provider);}
            finally{field.release();}
        }else filler.fillArray(values,provider);
    }

}
