package com.abto.minecraft.mixin;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.AirCells;
import com.abto.minecraft.BandBiomes;
import com.abto.minecraft.C2meGeneration;
import com.abto.minecraft.ColumnNoiseGenerator;
import com.abto.minecraft.PieceField;
import com.abto.minecraft.TiledNoiseGenerator;
import com.abto.minecraft.WideNoiseGenerator;
import java.util.concurrent.Executor;
import java.util.function.Predicate;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The native noise/biome bodies keep their futures and locks, without a second worker handoff. */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseExecutorMixin {
    @Shadow private NoiseChunk createNoiseChunk(
            ChunkAccess chunk,StructureManager structures,
            Blender blender,RandomState state){
        throw new AssertionError();
    }
    @Inject(method="doFill",at=@At("HEAD"),cancellable=true,require=1)
    private void abto$columns(Blender blender,
            StructureManager structures,RandomState state,
            ChunkAccess chunk,int min,int count,
            CallbackInfoReturnable<ChunkAccess> result){
        if(!((Object)this instanceof ColumnNoiseGenerator generator)
                ||!generator.columns(chunk)||min!=-4||count!=24)return;
        var cell=chunk.getOrCreateNoiseChunk(c->createNoiseChunk(c,structures,blender,state));
        generator.fillColumns(cell,chunk,state);
        result.setReturnValue(chunk);
    }
    @Redirect(method="iterateNoiseColumn",
        at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseChunk;selectCellYZ(II)V"),require=1,allow=1)
    private void abto$selectColumn(NoiseChunk noise,int slab,int row,
            LevelHeightAccessor world,RandomState random,
            int x,int z,MutableObject<NoiseColumn> result,
            Predicate<BlockState> stop){
        if((Object)this instanceof ColumnNoiseGenerator generator
                &&generator.generatorSettings().is(NoiseGeneratorSettings.OVERWORLD))
            ((AirCells)noise).abto$singleColumn(x,z);
        noise.selectCellYZ(slab,row);
    }
    @Redirect(method="createNoiseChunk",
        at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/Beardifier;forStructuresInChunk(Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/ChunkPos;)Lnet/minecraft/world/level/levelgen/Beardifier;"),require=1,allow=1)
    private Beardifier abto$pieceField(StructureManager structures,
            ChunkPos position){
        var original=Beardifier.forStructuresInChunk(structures,position);
        if((Object)this instanceof ColumnNoiseGenerator generator
                &&original!=Beardifier.EMPTY
                &&generator.generatorSettings().is(NoiseGeneratorSettings.OVERWORLD))
            return new PieceField(position,(BeardifierAccess)original);
        return original;
    }
    @ModifyArg(method={"createBiomes","fillFromNoise"},
        at=@At(value="INVOKE",target="Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"),
        index=1,require=2,allow=2)
    private Executor abto$generationWorker(Executor original) {
        return RegionExecutor.continueOnWorker(original);
    }

    @ModifyVariable(method="doFill",at=@At("STORE"),index=24,require=1,allow=1)
    private int abto$startHeight(int y,Blender blender,
            StructureManager structures,RandomState state,
            ChunkAccess chunk,int min,int count){
        if(!((Object)this instanceof TiledNoiseGenerator generator)
                ||SharedConstants.DEBUG_AQUIFERS||!C2meGeneration.compatible())return y;
        var noise=chunk.getOrCreateNoiseChunk(c->{throw new IllegalStateException("missing active noise chunk");});
        return ((AirCells)noise).abto$skipAir(generator.getSeaLevel(),y)?-1:y;
    }

    @Redirect(method={"createNoiseChunk","iterateNoiseColumn","getInterpolatedNoiseValue","fillFromNoise"},
        at=@At(value="INVOKE",target="Lnet/minecraft/core/Holder;value()Ljava/lang/Object;"),require=4)
    private Object abto$worldSettings(Holder<?> entry){
        if((Object)this instanceof WideNoiseGenerator wide&&entry==wide.generatorSettings())return wide.terrain();
        return entry.value();
    }

    @Redirect(method="doFill",
            at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseChunk;updateForY(ID)V"),require=1,allow=1)
    private void abto$advanceY(NoiseChunk cell,int position,double fraction){
        ((AirCells)cell).abto$y(position,fraction);
    }


    @Redirect(method="doFill",
            at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseChunk;updateForX(ID)V"),require=1,allow=1)
    private void abto$advanceX(NoiseChunk cell,int position,double fraction){
        ((AirCells)cell).abto$x(position,fraction);
    }


    @Redirect(method="doFill",
            at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseChunk;updateForZ(ID)V"),require=1,allow=1)
    private void abto$advanceZ(NoiseChunk cell,int position,double fraction){
        ((AirCells)cell).abto$z(position,fraction);
    }


    @ModifyArg(method="doCreateBiomes",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/chunk/ChunkAccess;fillBiomesFromNoise(Lnet/minecraft/world/level/biome/BiomeResolver;Lnet/minecraft/world/level/biome/Climate$Sampler;)V"),index=0,require=1)
    private BiomeResolver abto$verticalBands(BiomeResolver resolver){
        if(!((Object)this instanceof WideNoiseGenerator generator)
                ||!generator.generatorSettings().is(NoiseGeneratorSettings.OVERWORLD))return resolver;
        return new BandBiomes(resolver);
    }

}
