package com.abto.minecraft.mixin;

import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelChunkSection.class)
public interface SectionCountAccess {
    @Accessor("nonEmptyBlockCount") short abto$nonEmpty();
    @Accessor("nonEmptyBlockCount") void abto$nonEmpty(short count);
}
