package com.abto.minecraft.mixin;

import java.util.List;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Beardifier.class)
public interface BeardifierAccess {
    @Accessor("pieces") List<Beardifier.Rigid> abto$pieces();
    @Accessor("junctions") List<JigsawJunction> abto$joins();
    @Accessor("affectedBox") BoundingBox abto$bounds();
}
