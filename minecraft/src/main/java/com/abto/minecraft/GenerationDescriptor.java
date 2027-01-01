package com.abto.minecraft;

import com.abto.core.Snapshot;
import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.BuiltInRegistries;

public final class GenerationDescriptor {
    private GenerationDescriptor() {}
    public static final String NATIVE="{}";
    public static boolean reliefOverworld(String descriptor){
        try{
            var root=JsonParser.parseString(descriptor).getAsJsonObject();
            var dim=root.getAsJsonObject("dimensions").getAsJsonObject("minecraft:overworld");
            return "abto:relief_noise_v6".equals(dim.getAsJsonObject("generator").get("type").getAsString());
        }catch(RuntimeException unsupported){return false;}
    }
    public static boolean ordered(String descriptor) {
        try {
            var dimensions=JsonParser.parseString(descriptor).getAsJsonObject().getAsJsonObject("dimensions");
            return dimensions!=null&&dimensions.size()>0&&dimensions.asMap().values().stream().allMatch(v->
                Set.of("abto:ordered_noise_v1","abto:ordered_noise_v2","abto:ordered_noise_v3","abto:ordered_noise_v4","abto:ordered_noise_v5","abto:relief_noise_v6").contains(v.getAsJsonObject().getAsJsonObject("generator").get("type").getAsString()));
        }catch(RuntimeException error){return false;}
    }
    public static byte[] fingerprint(String generator) {
        var value=new StringBuilder("ABTO/"+com.abto.core.Protocol.VERSION+";OrderedNoise/v1;PristineBeforePostprocess/v1;UnlitDecoration/v1;DeferredBaselineLighting/v1;CoherentDecorationWorkingSet/v1;Minecraft/26.2;Forge/65.1.3;C2ME/276cf8d17fb7801023c23ee0cecdab29fce2877e\n");
        value.append(canonical(JsonParser.parseString(generator))).append('\n');
        for(var state:Block.BLOCK_STATE_REGISTRY)value.append(Block.BLOCK_STATE_REGISTRY.getId(state)).append(':').append(state).append('\n');
        BuiltInRegistries.BLOCK_ENTITY_TYPE.forEach(t->value.append(BuiltInRegistries.BLOCK_ENTITY_TYPE.getId(t)).append(':').append(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(t)).append('\n'));
        return Snapshot.sha256(value.toString().getBytes(StandardCharsets.UTF_8));
    }
    static JsonElement canonical(JsonElement e) {
        if(e.isJsonObject()){var result=new JsonObject();new TreeMap<>(e.getAsJsonObject().asMap()).forEach((k,v)->result.add(k,canonical(v)));return result;}
        if(e.isJsonArray()){var result=new JsonArray();e.getAsJsonArray().forEach(v->result.add(canonical(v)));return result;}
        return e;
    }
}
