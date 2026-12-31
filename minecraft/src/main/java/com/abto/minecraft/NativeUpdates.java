package com.abto.minecraft;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.ChunkPos;

/** Bounded, immutable copies of native updates; never constructs terrain corrections. */
public final class NativeUpdates {
    private NativeUpdates() {}
    public record Copy(Packet<ClientGamePacketListener> packet,int bytes) {}
    public static Long position(Packet<?> packet) {
        if(packet instanceof ClientboundChunksBiomesPacket p&&p.chunkBiomeData().size()==1)return p.chunkBiomeData().getFirst().pos().pack();
        if(packet instanceof ClientboundBlockEventPacket p)return new ChunkPos(p.getPos().getX()>>4,p.getPos().getZ()>>4).pack();
        if(packet instanceof ClientboundBlockUpdatePacket p)return new ChunkPos(p.getPos().getX()>>4,p.getPos().getZ()>>4).pack();
        if(packet instanceof ClientboundBlockEntityDataPacket p)return new ChunkPos(p.getPos().getX()>>4,p.getPos().getZ()>>4).pack();
        if(packet instanceof ClientboundLightUpdatePacket p)return new ChunkPos(p.getX(),p.getZ()).pack();
        if(packet instanceof ClientboundSectionBlocksUpdatePacket p) {
            Long[] position={null};p.runUpdates((pos,state)->{if(position[0]==null)position[0]=new ChunkPos(pos.getX()>>4,pos.getZ()>>4).pack();});return position[0];
        }
        return null;
    }
    public static Copy copy(Packet<?> packet,RegistryAccess registries) {
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(256,2*1024*1024),registries);
        try {
            Packet<ClientGamePacketListener> result;
            if(packet instanceof ClientboundBlockEventPacket p){ClientboundBlockEventPacket.STREAM_CODEC.encode(buf,p);result=ClientboundBlockEventPacket.STREAM_CODEC.decode(buf);}
            else if(packet instanceof ClientboundBlockUpdatePacket p){ClientboundBlockUpdatePacket.STREAM_CODEC.encode(buf,p);result=ClientboundBlockUpdatePacket.STREAM_CODEC.decode(buf);}
            else if(packet instanceof ClientboundBlockEntityDataPacket p){ClientboundBlockEntityDataPacket.STREAM_CODEC.encode(buf,p);result=ClientboundBlockEntityDataPacket.STREAM_CODEC.decode(buf);}
            else if(packet instanceof ClientboundLightUpdatePacket p){ClientboundLightUpdatePacket.STREAM_CODEC.encode(buf,p);result=ClientboundLightUpdatePacket.STREAM_CODEC.decode(buf);}
            else if(packet instanceof ClientboundSectionBlocksUpdatePacket p){ClientboundSectionBlocksUpdatePacket.STREAM_CODEC.encode(buf,p);result=ClientboundSectionBlocksUpdatePacket.STREAM_CODEC.decode(buf);}
            else if(packet instanceof ClientboundChunksBiomesPacket p){ClientboundChunksBiomesPacket.STREAM_CODEC.encode(buf,p);result=ClientboundChunksBiomesPacket.STREAM_CODEC.decode(buf);}
            else throw new IllegalArgumentException("unsupported initial-wait update: "+packet.type());
            return new Copy(result,buf.writerIndex());
        } finally {buf.release();}
    }
}
