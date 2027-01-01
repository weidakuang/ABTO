package com.abto.gametest.mixin;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Disposable GameTest authority world only; no production preset substitution. */
@Mixin(GameTestServer.class)
public abstract class OrderedTestWorldMixin {
    @Redirect(method="*",at=@At(value="FIELD",target="Lnet/minecraft/world/level/levelgen/presets/WorldPresets;FLAT:Lnet/minecraft/resources/ResourceKey;",opcode=Opcodes.GETSTATIC))
    private static ResourceKey<WorldPreset> abto$preset(){return ResourceKey.create(Registries.WORLD_PRESET,Identifier.parse(Boolean.getBoolean("abto.auditRelief")?"abto:relief_v6":Boolean.getBoolean("abto.auditColumnOrder")?"abto:ordered_v5":Boolean.getBoolean("abto.auditWideOrder")?"abto:ordered_v4":Boolean.getBoolean("abto.auditTiledOrder")?"abto:ordered_v3":Boolean.getBoolean("abto.auditCompactOrder")?"abto:ordered_v2":"abto:ordered_v1"));}
    @Redirect(method="*",at=@At(value="FIELD",target="Lnet/minecraft/gametest/framework/GameTestServer;WORLD_OPTIONS:Lnet/minecraft/world/level/levelgen/WorldOptions;",opcode=Opcodes.GETSTATIC))
    private static WorldOptions abto$options(){return new WorldOptions(Long.getLong("abto.auditSeed",0),true,false);}
}
