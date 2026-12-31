package com.abto.minecraft;

import com.abto.core.TlsPipe;
import java.util.function.BiConsumer;
import net.minecraft.network.Connection;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.SimpleChannel;
import net.minecraftforge.event.network.CustomPayloadEvent;

public final class AbtoNetwork {
    private static SimpleChannel channel;
    public record Record(byte[] data) {}
    private AbtoNetwork() {}
    public static void register(BiConsumer<Record,CustomPayloadEvent.Context> receiver) {
        channel=ChannelBuilder.named("abto:tls").networkProtocolVersion(com.abto.core.Protocol.VERSION).simpleChannel();
        channel.messageBuilder(Record.class,0)
                .encoder((record,buf)->buf.writeByteArray(record.data))
                .decoder(buf->new Record(buf.readByteArray(TlsPipe.MAX_RECORD_FRAGMENT)))
                .consumerNetworkThread((record,ctx)->{Measurements.record("received",record.data.length);receiver.accept(record,ctx);ctx.setPacketHandled(true);}).add();
        channel.build();
    }
    public static void send(Connection connection,byte[] record) {Measurements.record("sent",record.length);channel.send(new Record(record),connection);}
}
