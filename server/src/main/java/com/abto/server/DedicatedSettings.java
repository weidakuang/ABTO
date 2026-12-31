package com.abto.server;

import com.abto.core.ServerLoadPolicy;
import com.abto.minecraft.AbtoConfig;
import java.nio.file.Files;
import java.util.Properties;

public final class DedicatedSettings {
    private static ServerLoadPolicy limits=ServerLoadPolicy.defaults();
    private DedicatedSettings(){}
    public static ServerLoadPolicy limits(){return limits;}
    static void load(){
        AbtoConfig.load(file->{
            var options=com.abto.core.RuntimeOptions.load(file,System.getProperties());
            try(var in=Files.newBufferedReader(file)){
                var values=new Properties();values.load(in);
                limits=ServerLoadPolicy.from(values,System.getProperties());
                com.mojang.logging.LogUtils.getLogger().info("ABTO dedicated load policy: generationCeiling={}, codecCeiling={}, adaptive={}, targetMspt={}",limits.generationCeiling(),limits.codecCeiling(),limits.adaptive(),limits.targetMspt());
                return limits.constrain(options);
            }catch(java.io.IOException e){throw new IllegalStateException("ABTO dedicated settings unavailable",e);}
        });
    }
}
