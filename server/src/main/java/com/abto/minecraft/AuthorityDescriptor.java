package com.abto.minecraft;

import com.mojang.serialization.JsonOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.WorldGenSettings;

public final class AuthorityDescriptor {
    private AuthorityDescriptor(){}
    public static String of(MinecraftServer server) {
        return GenerationDescriptor.canonical(WorldGenSettings.CODEC.encodeStart(server.registryAccess().createSerializationContext(JsonOps.INSTANCE),server.getWorldGenSettings()).getOrThrow()).toString();
    }
}
