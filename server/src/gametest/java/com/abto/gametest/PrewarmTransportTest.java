package com.abto.gametest;

import com.abto.minecraft.PrewarmRecordQueue;
import com.abto.core.TlsPipe;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.minecraft.network.*;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;

/** Actual Netty/native protocol tasks, independent of TLS and chunk digests. */
public final class PrewarmTransportTest {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void run(net.minecraft.gametest.framework.GameTestHelper test){
        var received=new ArrayList<Integer>();var configured=new boolean[]{false};
        var queue=new PrewarmRecordQueue(fragment->{check(configured[0],"sent before whole native task finished");received.add((int)fragment[0]);});
        var ch=new EmbeddedChannel();
        ch.pipeline().addLast("outbound_config",new UnconfiguredPipelineHandler.Outbound());
        ch.pipeline().addLast("records",queue);
        queue.submit(new byte[]{1});queue.submit(new byte[]{2});
        check(received.isEmpty(),"fragment sent without codec");
        var resume=UnconfiguredPipelineHandler.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND).andThen(ctx->configured[0]=true);
        ch.writeAndFlush(resume).syncUninterruptibly();
        queue.submit(new byte[]{3});check(received.equals(List.of(1,2,3)),"lost/reordered fragments");
        // A second configuration transition on the same channel must work too.
        ch.pipeline().replace("encoder","outbound_config",new UnconfiguredPipelineHandler.Outbound());configured[0]=false;
        queue.submit(new byte[]{4});check(received.size()==3,"second transition was bypassed");
        ch.writeAndFlush(UnconfiguredPipelineHandler.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND).andThen(ctx->configured[0]=true)).syncUninterruptibly();
        check(received.equals(List.of(1,2,3,4)),"second resume");
        ch.pipeline().replace("encoder","outbound_config",new UnconfiguredPipelineHandler.Outbound());
        queue.submit(new byte[]{5});ch.close();
        check(received.size()==4,"closed connection leaked fragments");ch.finishAndReleaseAll();
        int[] unexpected={0};var limited=new PrewarmRecordQueue(fragment->unexpected[0]++);
        var full=new EmbeddedChannel(new UnconfiguredPipelineHandler.Outbound(),limited);
        boolean rejected=false;
        try{for(int i=0;i<256;i++)limited.submit(new byte[TlsPipe.MAX_RECORD_FRAGMENT]);}
        catch(IllegalStateException expected){rejected=true;}
        check(rejected&&!full.isActive()&&unexpected[0]==0,"unbounded paused queue");full.finishAndReleaseAll();
        System.out.println("ABTO_PREWARM_TRANSPORT_PASS fifo=true native_transition=true close=true bounded=true");test.succeed();
    }
}
