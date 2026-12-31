package com.abto.minecraft.mixin;

import com.abto.minecraft.OreVisits;
import java.util.BitSet;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(OreFeature.class)
public abstract class OreVisitsMixin {
    @Redirect(method="doPlace",at=@At(value="NEW",target="(I)Ljava/util/BitSet;"),require=1,allow=1)
    private BitSet abto$visits(int size){
        return new OreVisits(size);
    }
}
