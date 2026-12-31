package com.abto.gametest;

import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.feature.*;
import net.minecraft.world.level.levelgen.feature.configurations.*;
import net.minecraft.world.level.levelgen.feature.featuresize.TwoLayersFeatureSize;
import net.minecraft.world.level.levelgen.feature.foliageplacers.BlobFoliagePlacer;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.feature.trunkplacers.StraightTrunkPlacer;

/** Validate the generator before excluding sources. Checking only the sources
 * that happen to run would miss an excluded source with an oversized feature.
 * This whitelist is deliberately limited to the experimental native rules. */
final class NativeFeatureFootprintRules {
    static void validate(NativeFeaturesPrototype.Base base){
        var registry=base.registries().lookupOrThrow(Registries.CONFIGURED_FEATURE);
        tree(base,registry.getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE,Identifier.withDefaultNamespace("oak"))).value(),false);
        tree(base,registry.getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE,Identifier.withDefaultNamespace("birch"))).value(),true);
        ore(registry.getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE,Identifier.withDefaultNamespace("ore_iron"))).value());
    }
    static void tree(NativeFeaturesPrototype.Base base,ConfiguredFeature<?,?> feature,boolean birch){
        if(feature.feature().getClass()!=TreeFeature.class||feature.config().getClass()!=TreeConfiguration.class)throw new IllegalArgumentException("compact rules require native straight blob trees");
        var actual=(TreeConfiguration)feature.config();
        var expected=new TreeConfiguration.TreeConfigurationBuilder(BlockStateProvider.simple(birch?Blocks.BIRCH_LOG:Blocks.OAK_LOG),new StraightTrunkPlacer(birch?5:4,2,0),
            BlockStateProvider.simple(birch?Blocks.BIRCH_LEAVES:Blocks.OAK_LEAVES),new BlobFoliagePlacer(ConstantInt.of(2),ConstantInt.of(0),3),new TwoLayersFeatureSize(1,0,1),
            TreeConfiguration.defaultPlaceBelowTreeTrunkProvider(base.registries().lookupOrThrow(Registries.BIOME))).ignoreVines().build();
        if(actual.trunkPlacer.getClass()!=expected.trunkPlacer.getClass()||actual.foliagePlacer.getClass()!=expected.foliagePlacer.getClass()||actual.minimumSize.getClass()!=expected.minimumSize.getClass()
            ||actual.trunkProvider.getClass()!=expected.trunkProvider.getClass()||actual.foliageProvider.getClass()!=expected.foliageProvider.getClass()||actual.belowTrunkProvider.getClass()!=expected.belowTrunkProvider.getClass())throw new IllegalArgumentException("compact tree implementation differs");
        var ops=base.registries().createSerializationContext(JsonOps.INSTANCE);
        if(!TreeConfiguration.CODEC.encodeStart(ops,actual).getOrThrow().equals(TreeConfiguration.CODEC.encodeStart(ops,expected).getOrThrow()))throw new IllegalArgumentException("compact tree parameters differ");
    }
    static void ore(ConfiguredFeature<?,?> feature){
        if(feature.feature().getClass()!=OreFeature.class||feature.config().getClass()!=OreConfiguration.class||((OreConfiguration)feature.config()).size>9)throw new IllegalArgumentException("compact rules require native ore size at most nine");
        for(var target:((OreConfiguration)feature.config()).targetStates)if(!target.state.is(Blocks.IRON_ORE)&&!target.state.is(Blocks.DEEPSLATE_IRON_ORE))throw new IllegalArgumentException("compact rules require iron states");
    }
    static void base(NativeFeaturesPrototype.Base base){
        for(var sections:base.chunks().values())for(var section:sections)if(section.maybeHas(state->state.is(BlockTags.PREVENTS_NEARBY_LEAF_DECAY)||state.hasProperty(LeavesBlock.DISTANCE)))throw new IllegalArgumentException("compact base already contains wood/foliage");
    }
}
