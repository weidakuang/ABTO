package com.abto.minecraft.mixin;

import com.abto.minecraft.generation.RamFile;
import java.io.File;
import java.nio.file.Path;
import net.minecraft.world.level.storage.PlayerDataStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(PlayerDataStorage.class)
public abstract class PlayerStorageMixin {
    @Redirect(method="<init>",at=@At(value="INVOKE",target="Ljava/nio/file/Path;toFile()Ljava/io/File;"))
    private File abto$memoryPath(Path path){return "jimfs".equals(path.getFileSystem().provider().getScheme())?new RamFile(path):path.toFile();}
}
