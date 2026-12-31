package com.abto.minecraft.mixin;

import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PalettedContainer.class)
public interface PaletteWriteAccess<T> {
    @Invoker("set") void abto$store(int index,T value);
}
