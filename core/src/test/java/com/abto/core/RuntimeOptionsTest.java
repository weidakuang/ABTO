package com.abto.core;

import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RuntimeOptionsTest {
    @TempDir Path temp;
    @Test void freshInstallNeedsNoLauncherArguments() throws Exception {
        var file=temp.resolve("config/abto.properties");
        var options=RuntimeOptions.load(file,new Properties());
        assertTrue(options.localGeneration());assertTrue(options.parallelGeneration());assertTrue(options.densityCompiler());
        assertEquals(4,options.generationThreads());assertEquals(2,options.codecThreads());assertEquals(2,options.ioThreads());
        assertEquals(3000,options.candidateWaitMillis());
        assertEquals(16,options.transferWindow());
        assertEquals(8,ServerLoadPolicy.baselineCapacity(options.transferWindow()));
        assertEquals(8,ServerLoadPolicy.baselineCapacity(1));
        assertEquals(24,ServerLoadPolicy.baselineCapacity(24));
        assertEquals(32,ServerLoadPolicy.baselineCapacity(48));
        assertEquals(32,ServerLoadPolicy.baselineCapacity(64));
        assertThrows(IllegalArgumentException.class,()->ServerLoadPolicy.baselineCapacity(0));
        assertThrows(IllegalArgumentException.class,()->ServerLoadPolicy.baselineCapacity(65));
        assertTrue(Files.isRegularFile(file));
        var values=new Properties();try(var reader=Files.newBufferedReader(file)){values.load(reader);}
        assertEquals("auto",values.getProperty("server-generation-ceiling"));
        assertEquals(4,ServerLoadPolicy.from(values,new Properties(),10).generationCeiling());
    }
    @Test void fileSettingsSurviveAndLegacyArgumentsStillOverride() throws Exception {
        var file=temp.resolve("abto.properties");
        String original="local-generation=false\nparallel-generation=false\ngeneration-threads=1\nserver-generation-ceiling=2\n";
        Files.writeString(file,original);
        var configured=RuntimeOptions.load(file,new Properties());
        assertTrue(configured.densityCompiler(),"old configurations also enable compilation without launcher arguments");
        assertEquals(16,configured.transferWindow(),"old installation must receive the safe default without launcher arguments");
        assertFalse(configured.localGeneration());assertFalse(configured.parallelGeneration());assertEquals(1,configured.generationThreads());
        var overrides=new Properties();overrides.setProperty("abto.experimentalLocalGeneration","true");overrides.setProperty("abto.generationThreads","3");overrides.setProperty("abto.transferWindow","32");
        var overridden=RuntimeOptions.load(file,overrides);
        assertTrue(overridden.localGeneration());assertFalse(overridden.parallelGeneration());assertEquals(3,overridden.generationThreads());
        assertEquals(original,Files.readString(file));
        var values=new Properties();try(var reader=Files.newBufferedReader(file)){values.load(reader);}
        assertEquals(2,ServerLoadPolicy.from(values,new Properties(),10).generationCeiling());
        assertEquals(32,overridden.transferWindow());
    }
    @Test void invalidValuesCannotSilentlyDisableGenerationOrCreateHugePools() throws Exception {
        var file=temp.resolve("abto.properties");
        for(String value:new String[]{"local-generation=treu","density-compiler=treu","generation-threads=0","generation-threads=100000","codec-threads=3","io-threads=-1","candidate-wait-ms=49","candidate-wait-ms=5001","transfer-window=0","transfer-window=65"}) {
            Files.writeString(file,value);assertThrows(IOException.class,()->RuntimeOptions.load(file,new Properties()));
        }
    }
    @Test void compilerRollbackSurvivesServerLimitsAndOldOverrides() throws Exception {
        var file=temp.resolve("abto.properties");Files.writeString(file,"density-compiler=false\n");
        var options=RuntimeOptions.load(file,new Properties());
        assertFalse(options.densityCompiler());assertFalse(ServerLoadPolicy.defaults().constrain(options).densityCompiler());
        var overrides=new Properties();overrides.setProperty("abto.experimentalDensityCompiler","true");
        assertTrue(RuntimeOptions.load(file,overrides).densityCompiler());
        Files.writeString(file,"density-compiler=true\n");overrides.setProperty("abto.experimentalDensityCompiler","false");
        assertFalse(RuntimeOptions.load(file,overrides).densityCompiler());
    }
}
