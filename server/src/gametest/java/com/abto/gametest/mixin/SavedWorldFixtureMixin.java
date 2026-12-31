package com.abto.gametest.mixin;

import java.nio.file.*;
import net.minecraft.gametest.framework.GameTestMainUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** GameTest resets its universe at startup; copy the fixture only AFTER that reset. */
@Mixin(GameTestMainUtil.class)
public abstract class SavedWorldFixtureMixin {
    @Inject(method="createOrResetDir",at=@At("RETURN"))
    private static void abto$copy(String universe,CallbackInfo ci)throws java.io.IOException {
        var source=Path.of(System.getProperty("abto.auditWorldFixture")).toRealPath();
        var target=Path.of(universe,"gametestworld").toAbsolutePath().normalize();
        if(target.startsWith(source)||source.startsWith(target))throw new IllegalArgumentException("fixture must be separate from test world");
        org.apache.commons.io.FileUtils.copyDirectory(source.toFile(),target.toFile());
        if(Files.mismatch(source.resolve("level.dat"),target.resolve("level.dat"))!=-1)throw new AssertionError("fixture copy differs");
        System.out.println("ABTO_SAVED_WORLD_FIXTURE_COPIED");
    }
}
