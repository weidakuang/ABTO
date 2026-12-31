package com.abto.core;

import java.util.Properties;

/** Dedicated-server ceilings; never reduce the remote client's worker setting. */
public record ServerLoadPolicy(int generationCeiling,int codecCeiling,boolean adaptive,int targetMspt) {
    public ServerLoadPolicy {
        if(generationCeiling<1||generationCeiling>16||codecCeiling<1||codecCeiling>2||targetMspt<10||targetMspt>45)
            throw new IllegalArgumentException("invalid dedicated-server load policy");
    }
    public static ServerLoadPolicy defaults(){return defaults(Runtime.getRuntime().availableProcessors());}
    /** Resolve against a supplied JVM-visible capacity; no OS affinity or quota changes. */
    public static ServerLoadPolicy defaults(int processors){
        if(processors<1)throw new IllegalArgumentException("available processors must be positive");
        // A worker ceiling, not a CPU quota: native lighting, I/O and gameplay
        // have their own threads. Leave headroom and let the MSPT governor retreat.
        return new ServerLoadPolicy(Math.clamp(processors/2,1,4),1,true,35);
    }
    public static ServerLoadPolicy from(Properties file,Properties overrides){
        return from(file,overrides,Runtime.getRuntime().availableProcessors());
    }
    public static ServerLoadPolicy from(Properties file,Properties overrides,int processors){
        String adaptive=value(file,overrides,"adaptive-generation","adaptiveGeneration","true");
        if(!adaptive.equalsIgnoreCase("true")&&!adaptive.equalsIgnoreCase("false"))throw new IllegalArgumentException("invalid adaptive generation flag");
        String ceiling=value(file,overrides,"generation-ceiling","generationCeiling","auto");
        int generation=ceiling.equalsIgnoreCase("auto")?defaults(processors).generationCeiling():Integer.parseInt(ceiling);
        return new ServerLoadPolicy(generation,
            Integer.parseInt(value(file,overrides,"codec-ceiling","codecCeiling","1")),Boolean.parseBoolean(adaptive),
            Integer.parseInt(value(file,overrides,"target-mspt","targetMspt","35")));
    }
    private static String value(Properties file,Properties overrides,String key,String property,String fallback){
        return overrides.getProperty("abto.server."+property,file.getProperty("server-"+key,fallback)).strip();
    }
    public static int baselineCapacity(int window){
        if(window<1||window>Protocol.MAX_CANDIDATE_WINDOW)throw new IllegalArgumentException("transfer window");
        return window<=16?8:Math.min(32,window);
    }
    public RuntimeOptions constrain(RuntimeOptions requested){
        return new RuntimeOptions(requested.localGeneration(),requested.parallelGeneration(),Math.min(requested.generationThreads(),generationCeiling),
            Math.min(requested.codecThreads(),codecCeiling),requested.ioThreads(),requested.candidateWaitMillis(),requested.transferWindow(),requested.densityCompiler());
    }
}
