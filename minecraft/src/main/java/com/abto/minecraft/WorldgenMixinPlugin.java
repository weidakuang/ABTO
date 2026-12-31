package com.abto.minecraft;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Disabled experiments must leave native hot entry points intact, not just return early. */
public final class WorldgenMixinPlugin implements IMixinConfigPlugin {
    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return switch(mixinClassName) {
            case "com.abto.minecraft.mixin.PerlinOctavesMixin" -> Boolean.getBoolean("abto.experimentalPerlinOctaves");
            case "com.abto.minecraft.mixin.InterpolatorArrayMixin", "com.abto.minecraft.mixin.InterpolatorArrayEntryMixin" ->
                Boolean.getBoolean("abto.experimentalInterpolatorArrays")
                    || Boolean.getBoolean("abto.diagnosticKeepDisabledInterpolatorMixin");
            default -> true;
        };
    }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
