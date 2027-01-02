package com.abto.minecraft.mixin;

import com.abto.minecraft.generation.MemoryServer;
import java.util.concurrent.Executor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(SectionStorage.class)
public abstract class CandidateSectionMixin {
    @Shadow @Final protected LevelHeightAccessor levelHeightAccessor;

    @ModifyArg(method="tryRead", at=@At(value="INVOKE",
        target="Ljava/util/concurrent/CompletableFuture;thenApplyAsync(Ljava/util/function/Function;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"),
        index=1, require=1, allow=1)
    private Executor abto$sectionParser(Executor original) {
        if (levelHeightAccessor instanceof ServerLevel level && MemoryServer.freshRelief(level))
            return ((MemoryServer)level.getServer()).generationWorkers();
        return original;
    }
}
