package com.abto.minecraft;
import com.abto.core.*;
import java.util.function.BiConsumer;
import net.minecraft.network.Connection;
import net.minecraftforge.network.*;
import net.minecraftforge.event.network.CustomPayloadEvent;
/** Separate TLS pipe; records may finish across the configuration-to-play boundary. */
public final class PrewarmNetwork {
    public record Start(){}
    public record Record(byte[] bytes){}
    private static SimpleChannel channel;
    private PrewarmNetwork(){}
    public static void register(BiConsumer<Start,CustomPayloadEvent.Context> start,BiConsumer<Record,CustomPayloadEvent.Context> receive){
        channel=ChannelBuilder.named("abto:prewarm").networkProtocolVersion(Protocol.VERSION).simpleChannel();
        channel.messageBuilder(Start.class,0,NetworkDirection.CONFIGURATION_TO_CLIENT)
            .encoder((m,b)->{}).decoder(b->{if(b.isReadable())throw new IllegalArgumentException("invalid prewarm start");return new Start();})
            .consumerNetworkThread((m,c)->{start.accept(m,c);c.setPacketHandled(true);}).add();
        channel.messageBuilder(Record.class,1).encoder((m,b)->b.writeByteArray(m.bytes))
            .decoder(b->new Record(b.readByteArray(TlsPipe.MAX_RECORD_FRAGMENT)))
            .consumerNetworkThread((m,c)->{Measurements.record("received",m.bytes.length);receive.accept(m,c);c.setPacketHandled(true);}).add();
        channel.build();
    }
    public static void start(Connection connection){channel.send(new Start(),connection);}
    public static void send(Connection connection,byte[] bytes){
        var transport=connection.channel();
        Runnable submit=()->{
            if(!transport.isActive())return;
            var queue=transport.pipeline().get(PrewarmRecordQueue.class);
            if(queue==null){
                queue=new PrewarmRecordQueue(fragment->{Measurements.record("sent",fragment.length);channel.send(new Record(fragment),connection);});
                transport.pipeline().addLast("abto_prewarm_records",queue);
            }
            queue.submit(bytes);
        };
        // TlsPipe serializes emission, but it can emit on the IO worker OR this
        // event loop. Always enqueue: an inline send would overtake an earlier
        // worker emission whose event-loop task is still waiting to run.
        transport.eventLoop().execute(submit);
    }
}
