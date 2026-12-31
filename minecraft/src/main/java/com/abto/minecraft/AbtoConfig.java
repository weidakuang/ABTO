package com.abto.minecraft;

import com.abto.core.RuntimeOptions;
import net.minecraftforge.fml.loading.FMLPaths;

/** Loaded once during mod initialization, never from a generation worker or packet handler. */
public final class AbtoConfig {
    private static volatile RuntimeOptions options = RuntimeOptions.defaults();
    private AbtoConfig() {}
    public static RuntimeOptions options() { return options; }
    public interface Loader {RuntimeOptions read(java.nio.file.Path file)throws java.io.IOException;}
    public static void load(){load(file->RuntimeOptions.loadClient(file,System.getProperties()));}
    public static void load(Loader configure) {
        try {
            var file=FMLPaths.CONFIGDIR.get().resolve("abto.properties");
            options=configure.read(file);
            com.mojang.logging.LogUtils.getLogger().info(
                "ABTO settings: localGeneration={}, parallelGeneration={}, generationThreads={}, codecThreads={}, ioThreads={}, candidateWaitMillis={}, densityCompiler={}",
                options.localGeneration(), options.parallelGeneration(), options.generationThreads(), options.codecThreads(), options.ioThreads(), options.candidateWaitMillis(),options.densityCompiler());
        } catch (java.io.IOException|IllegalArgumentException e) { throw new IllegalStateException("ABTO configuration could not be loaded", e); }
    }
}
