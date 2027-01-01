package com.abto.minecraft;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class WorldgenRules {
    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> GENERATORS=DeferredRegister.create(Registries.CHUNK_GENERATOR,"abto");
    private static final DeferredRegister<TicketType> TICKETS=DeferredRegister.create(Registries.TICKET_TYPE,"abto");
    private static final java.util.function.Supplier<TicketType> DEPENDENCY=TICKETS.register("generation_dependency",()->new TicketType(TicketType.NO_TIMEOUT,TicketType.FLAG_LOADING));
    private static final java.util.function.Supplier<TicketType> RESIDENCY=TICKETS.register("candidate_residency",()->new TicketType(TicketType.NO_TIMEOUT,TicketType.FLAG_LOADING));
    private static final java.util.function.Supplier<TicketType> WORKING=TICKETS.register("candidate_decoration",()->new TicketType(TicketType.NO_TIMEOUT,TicketType.FLAG_LOADING));
    private static final java.util.function.Supplier<TicketType> AUTHORITY_WORKING=TICKETS.register("authority_decoration",()->new TicketType(TicketType.NO_TIMEOUT,TicketType.FLAG_LOADING));
    public static TicketType authorityDecorationTicket(){return AUTHORITY_WORKING.get();}
    public static TicketType residencyTicket(){return RESIDENCY.get();}
    public static TicketType decorationTicket(){return WORKING.get();}
    static{
        GENERATORS.register("ordered_noise_v1",()->OrderedNoiseGenerator.ORDERED_CODEC);
        GENERATORS.register("ordered_noise_v2",()->CompactOrderedNoiseGenerator.COMPACT_CODEC);
        GENERATORS.register("ordered_noise_v3",()->TiledNoiseGenerator.TILED_CODEC);
        GENERATORS.register("ordered_noise_v4",()->WideNoiseGenerator.WIDE_CODEC);
        GENERATORS.register("ordered_noise_v5",()->ColumnNoiseGenerator.COLUMN_CODEC);
        GENERATORS.register("relief_noise_v6",()->ReliefGenerator.RELIEF_CODEC);
    }
    private WorldgenRules(){}
    public static TicketType dependencyTicket(){return DEPENDENCY.get();}
    public static void register(){
        var bus=FMLJavaModLoadingContext.get().getModBusGroup();GENERATORS.register(bus);TICKETS.register(bus);
    }
}
