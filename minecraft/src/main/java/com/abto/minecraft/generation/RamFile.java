package com.abto.minecraft.generation;

import java.io.File;
import java.nio.file.*;

/** Bridge for vanilla's PlayerDataStorage constructor. Never resolves a host filesystem path. */
public final class RamFile extends File {
    private final Path path;
    public RamFile(Path path){super("ABTO-MEMORY-ONLY");this.path=path;}
    @Override public Path toPath(){return path;}
    @Override public boolean mkdirs(){try{Files.createDirectories(path);return true;}catch(Exception e){return false;}}
    @Override public boolean exists(){return Files.exists(path);}
    @Override public boolean isDirectory(){return Files.isDirectory(path);}
}
