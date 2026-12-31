package com.abto.minecraft.mixin;

import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PaletteResize;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.world.level.chunk.PalettedContainer$Data")
public abstract class EmptyPaletteMixin<T> {
    @Shadow @Final private BitStorage storage;
    @Shadow @Final private Palette<T> palette;

    @Inject(method="copyFrom",at=@At("HEAD"),cancellable=true,require=1)
    private void abto$expandSingle(Palette<T> source,BitStorage previous,CallbackInfo ci) {
        if(!(previous instanceof ZeroBitStorage)||source.getSize()!=1
                ||!(storage instanceof SimpleBitStorage)||storage.getSize()!=previous.getSize()
                ||!(palette instanceof LinearPalette<?>)||palette.getSize()!=0)return;
        // The first value is slot zero in the new empty linear palette.
        if(palette.idFor(source.valueFor(0),PaletteResize.noResizeExpected())==0){
            java.util.Arrays.fill(storage.getRaw(),0L);
            ci.cancel();
        }
    }
}
