package com.abto.minecraft.mixin;

import com.abto.minecraft.LocalRings;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkGeneratorStructureState.class)
public abstract class StructureRingsMixin implements LocalRings.Scope {
    @Shadow @Final private long concentricRingsSeed;
    @Shadow @Final private RandomState randomState;
    @Shadow @Final private BiomeSource biomeSource;
    @Unique private boolean abto$local;
    @Override public void abto$enableRings(){abto$local=true;}
    @Inject(method="generateRingPositions",at=@At("HEAD"),cancellable=true,require=1)
    private void abto$localized(Holder<StructureSet> set,ConcentricRingsStructurePlacement placement,
            CallbackInfoReturnable<CompletableFuture<List<ChunkPos>>> result){
        if(abto$local&&biomeSource instanceof MultiNoiseBiomeSource)
            result.setReturnValue(CompletableFuture.completedFuture(new LocalRings(concentricRingsSeed,biomeSource,randomState,placement)));
    }
}
