package com.abto.minecraft;

import com.abto.core.TlsPipe;
import io.netty.channel.*;
import java.util.ArrayDeque;
import java.util.function.Consumer;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.UnconfiguredPipelineHandler;

/** Connection-local TLS fragments held only while vanilla has no outbound codec.
 * All state and readiness checks belong to the channel event loop. In particular,
 * Connection.getProtocol() still reports the old protocol during this gap.
 */
public final class PrewarmRecordQueue extends ChannelDuplexHandler {
    private static final int MAX_BYTES=2*1024*1024,MAX_FRAGMENTS=256;
    private final ArrayDeque<byte[]> pending=new ArrayDeque<>();
    private final Consumer<byte[]> send;
    private ChannelHandlerContext context;
    private int bytes;
    public PrewarmRecordQueue(Consumer<byte[]> send){this.send=send;}
    @Override public void handlerAdded(ChannelHandlerContext ctx){context=ctx;}
    public void submit(byte[] fragment){
        var ctx=context;
        if(ctx==null||!ctx.executor().inEventLoop())throw new IllegalStateException("prewarm transport owner");
        if(!ctx.channel().isActive())return;
        if(fragment.length==0||fragment.length>TlsPipe.MAX_RECORD_FRAGMENT||pending.size()>=MAX_FRAGMENTS||bytes+fragment.length>MAX_BYTES){
            clear();ctx.close();throw new IllegalStateException("prewarm transport limit");
        }
        pending.addLast(fragment);bytes+=fragment.length;drain(ctx);
    }
    private void drain(ChannelHandlerContext ctx){
        while(ctx.channel().isActive()&&ctx.pipeline().get(PacketEncoder.class)!=null&&!pending.isEmpty()){
            byte[] fragment=pending.removeFirst();bytes-=fragment.length;send.accept(fragment);
        }
    }
    @Override public void write(ChannelHandlerContext ctx,Object message,ChannelPromise promise)throws Exception{
        ctx.write(message,promise);
        // Run after the WHOLE native configuration task, including updates to
        // Connection's outbound protocol and its bundle handler, has completed.
        if(message instanceof UnconfiguredPipelineHandler.OutboundConfigurationTask)drain(ctx);
    }
    private void clear(){pending.clear();bytes=0;}
    @Override public void channelInactive(ChannelHandlerContext ctx)throws Exception{clear();ctx.fireChannelInactive();}
    @Override public void handlerRemoved(ChannelHandlerContext ctx){clear();context=null;}
}
