package com.abto.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Properties;

/** Player-facing defaults. Security identity and keys are deliberately not configurable here. */
public record RuntimeOptions(boolean localGeneration, boolean parallelGeneration,
                             int generationThreads, int codecThreads, int ioThreads, int candidateWaitMillis, int transferWindow,
                             boolean densityCompiler) {
    public RuntimeOptions(boolean localGeneration,boolean parallelGeneration,int generationThreads,int codecThreads,int ioThreads,int candidateWaitMillis,int transferWindow){
        this(localGeneration,parallelGeneration,generationThreads,codecThreads,ioThreads,candidateWaitMillis,transferWindow,true);
    }
    public static RuntimeOptions defaults() { return new RuntimeOptions(true, true, 4, 2, 2, 3000, 16); }

    public static RuntimeOptions load(Path file, Properties overrides) throws IOException {
        return load(file,overrides,"""
                # ABTO: defaults are enabled; no launcher JVM arguments are required.
                # Changes take effect after restarting the game/server.
                # Compatibility checks and server authentication remain mandatory.
                local-generation=true
                parallel-generation=true
                # Compile supported native density expressions on generation workers.
                # Compatibility checks still apply; optional cache extensions stay off.
                density-compiler=true
                generation-threads=4
                codec-threads=2
                io-threads=2
                # Dedicated server only: additional ceilings leave room for gameplay/mods.
                # Client generation-threads is unchanged. Existing smaller settings win.
                # auto: half the JVM-visible logical processors, clamped to 1..4.
                # This is a worker limit, not a total CPU-use percentage.
                # Set an integer 1..16 for an explicit ceiling (e.g. 2 for mod-heavy servers).
                server-generation-ceiling=auto
                server-codec-ceiling=1
                server-adaptive-generation=true
                # Reduce new generation admissions at/above this rolling average MSPT.
                # Recover gradually after 5s at least 10ms below the target.
                server-target-mspt=35
                # Server: ordinary generation admissions (1..64), not CPU threads.
                # One extra urgent admission may be used when configured workers < logical CPUs.
                # Strict snapshots awaiting acceptance have a separate hard limit of 64.
                transfer-window=16
                # Background attempt budget; native terrain sending never waits for this budget.
                candidate-wait-ms=3000
                """);
    }
    public static RuntimeOptions loadClient(Path file, Properties overrides) throws IOException {
        return load(file,overrides,"""
                local-generation=true
                parallel-generation=true
                density-compiler=true
                generation-threads=4
                codec-threads=2
                io-threads=2
                """);
    }
    private static RuntimeOptions load(Path file, Properties overrides,String template) throws IOException {
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        try {
            Files.writeString(file, template, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        } catch (FileAlreadyExistsException ignored) {
            // Preserve the user's existing settings.
        }
        if (Files.size(file) > 16_384) throw new IOException("ABTO configuration is too large: " + file);
        var values = new Properties();
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { values.load(reader); }
        try {
            return new RuntimeOptions(
                bool(value(values, overrides, "local-generation", "experimentalLocalGeneration", "true")),
                bool(value(values, overrides, "parallel-generation", "experimentalParallelGeneration", "true")),
                threads(value(values, overrides, "generation-threads", "generationThreads", "4"), 16),
                threads(value(values, overrides, "codec-threads", "codecThreads", "2"), 2),
                threads(value(values, overrides, "io-threads", "ioThreads", "2"), 2),
                waitMillis(value(values, overrides, "candidate-wait-ms", "candidateWaitMillis", "3000")),
                threads(value(values, overrides, "transfer-window", "transferWindow", "16"),Protocol.MAX_CANDIDATE_WINDOW),
                bool(value(values, overrides, "density-compiler", "experimentalDensityCompiler", "true")));
        } catch (IllegalArgumentException e) { throw new IOException("Invalid ABTO settings in " + file + " or JVM overrides", e); }
    }
    private static String value(Properties values, Properties overrides, String key, String oldKey, String fallback) {
        return overrides.getProperty("abto." + oldKey, values.getProperty(key, fallback)).strip();
    }
    private static boolean bool(String value) {
        if (value.equalsIgnoreCase("true")) return true;
        if (value.equalsIgnoreCase("false")) return false;
        throw new IllegalArgumentException("Expected true or false");
    }
    private static int waitMillis(String value) {
        int result=Integer.parseInt(value);
        if(result<50||result>5000)throw new IllegalArgumentException("Candidate wait outside 50..5000 ms");
        return result;
    }
    private static int threads(String value, int max) {
        int result = Integer.parseInt(value);
        if (result < 1 || result > max) throw new IllegalArgumentException("Worker count outside 1.." + max);
        return result;
    }
}
