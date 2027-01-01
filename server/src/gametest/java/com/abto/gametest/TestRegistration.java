package com.abto.gametest;

import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class TestRegistration {
    private static final DeferredRegister<net.minecraft.server.level.TicketType> tickets=DeferredRegister.create(Registries.TICKET_TYPE,"abto");
    private static final java.util.function.Supplier<net.minecraft.server.level.TicketType> baseTicket=tickets.register("prototype_base",()->new net.minecraft.server.level.TicketType(net.minecraft.server.level.TicketType.NO_TIMEOUT,net.minecraft.server.level.TicketType.FLAG_LOADING));
    static net.minecraft.server.level.TicketType baseTicket(){return baseTicket.get();}
    public static void register() {
        tickets.register(FMLJavaModLoadingContext.get().getModBusGroup());
        DeferredRegister<Consumer<GameTestHelper>> functions=DeferredRegister.create(Registries.TEST_FUNCTION,"abto");
        functions.register("prewarm_transport",()->PrewarmTransportTest::run);
        functions.register("prewarm_region",()->PrewarmRegionTest::run);
        functions.register("native_snapshot",()->h->{try{NativeSnapshotTests.nativePacketRoundTrip(h);}catch(Exception e){throw new RuntimeException(e);}});
        functions.register("canonical_nbt",()->h->{try{NativeSnapshotTests.canonicalCompoundOrder(h);}catch(Exception e){throw new RuntimeException(e);}});
        functions.register("memory_generation",()->h->{try{NativeSnapshotTests.isolatedNativeGeneration(h);}catch(Exception e){throw new RuntimeException(e);}});
        functions.register("noise_generation",()->NoiseGenerationTest::run);
        functions.register("feature_thread_safety",()->FeatureThreadSafetyTest::run);
        functions.register("aquifer_parity",()->AquiferParityTest::run);
        functions.register("noise_parity",()->NoiseParityTest::run);
        functions.register("density_mapping",()->DensityMappingTest::run);
        functions.register("density_parity",()->DensityParityTest::run);
        functions.register("independent_features_prototype",()->IndependentFeaturesPrototypeTest::run);
        functions.register("native_features_prototype",()->NativeFeaturesPrototypeTest::run);
        functions.register("determinism_audit",()->DeterminismAuditTest::run);
        functions.register("pristine_digest",()->PristineDigestTest::run);
        functions.register("authority_determinism",()->AuthorityDeterminismTest::run);
        functions.register("pristine_generation",()->PristineGenerationTest::run);
        functions.register("native_baselines",()->NativeBaselineTest::run);
        functions.register("resident_generation",()->ResidentGenerationTest::run);
        functions.register("strict_transfer",()->com.abto.server.StrictTransferTest::run);
        functions.register("prewarm_cancellation",()->PrewarmCancellationTest::run);
        functions.register("ordered_cancellation",()->OrderedCancellationTest::run);
        functions.register("batch_generation",()->BatchGenerationTest::run);
        functions.register("transfer_regression",()->com.abto.server.TransferRegressionTest::run);
        functions.register("manifest_transfer",()->com.abto.server.ManifestTransferTest::run);
        functions.register("early_generation",()->com.abto.server.EarlyGenerationTest::run);
        functions.register("building_fixture",()->BuildingFixtureTest::run);
        functions.register(FMLJavaModLoadingContext.get().getModBusGroup());
    }
}
