package com.abto.minecraft;

import com.abto.core.*;
import io.netty.buffer.Unpooled;
import java.io.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;

public final class ChunkSnapshots {
    // Retain the diagnostic opt-out for same-artifact comparisons and troubleshooting.
    private static final boolean BULK_SECTIONS = Boolean.parseBoolean(System.getProperty("abto.experimentalSectionEncoding", "true"));
    private ChunkSnapshots() {}
    public record BlockEntityData(int packedXZ,int y,int type,CompoundTag tag) {}
    /** One live generation result. Native bytes never escape or refer to mutable world data. */
    public static final class Installable {
        private final Snapshot snapshot;
        private final byte[][] sections;
        private Installable(Snapshot snapshot,byte[][] sections){this.snapshot=snapshot;this.sections=sections;}
        public Snapshot snapshot(){return snapshot;}
    }
    /** Construct only on the chunk-owning thread. Fields remain private to a transfer. */
    public record Capture(int x,int z,int minSection,LevelChunkSection[] sections,
                          Map<Heightmap.Types,long[]> heights,List<BlockEntityData> blockEntities,byte[] light) {
        /** Empty native light masks mark an uninstalled generation baseline, not a final image. */
        public Capture withDeferredLighting() {
            return new Capture(x,z,minSection,sections,heights,blockEntities,new byte[6]);
        }
        /** Called while this detached capture is exclusively owned by the generation task. */
        public Installable installable(RegistryAccess registries) {
            var snapshot=canonical(registries);
            var encoded=new byte[sections.length][];
            var buffer=new FriendlyByteBuf(Unpooled.buffer(4096));
            try{
                for(int i=0;i<sections.length;i++){
                    buffer.clear();sections[i].write(buffer);
                    encoded[i]=new byte[buffer.readableBytes()];buffer.readBytes(encoded[i]);
                }
            }finally{buffer.release();}
            return new Installable(snapshot,encoded);
        }
        private byte[] metadata() {
            return Binary.write(out->{
                out.writeInt(x);out.writeInt(z);out.writeInt(minSection);out.writeInt(sections.length);
                out.writeInt(heights.size());
                for(var e:heights.entrySet()) {out.writeInt(e.getKey().ordinal());out.writeInt(e.getValue().length);for(long l:e.getValue())out.writeLong(l);}
                out.writeInt(blockEntities.size());
                for(var e:blockEntities) {out.writeInt(e.packedXZ);out.writeInt(e.y);out.writeInt(e.type);Binary.bytes(out,CanonicalNbt.encode(e.tag));}
            });
        }
        public byte[] packedBaseline(){
            var out=new FriendlyByteBuf(Unpooled.buffer());
            try{
                out.writeByteArray(metadata());
                out.writeByteArray(light);
                for(var section:sections)section.write(out);
                byte[] bytes=new byte[out.readableBytes()];
                out.readBytes(bytes);
                return bytes;
            }finally{out.release();}
        }
        public Snapshot canonical(RegistryAccess registries) {
            var parts=new TreeMap<Integer,Snapshot.Part>();
            var encoder=new CanonicalSectionEncoding();
            parts.put(0,Snapshot.Part.copyOf(metadata()));
            for(int i=0;i<sections.length;i++) {
                var section=sections[i];
                if(BULK_SECTIONS) {parts.put(i+1,encoder.part(section));continue;}
                parts.put(i+1,Snapshot.Part.copyOf(Binary.write(out->{
                    for(int y=0;y<16;y++)for(int z0=0;z0<16;z0++)for(int x0=0;x0<16;x0++)out.writeInt(Block.BLOCK_STATE_REGISTRY.getId(section.getBlockState(x0,y,z0)));
                    for(int y=0;y<4;y++)for(int z0=0;z0<4;z0++)for(int x0=0;x0<4;x0++)Binary.string(out,section.getNoiseBiome(x0,y,z0).unwrapKey().orElseThrow().identifier().toString());
                })));
            }
            parts.put(255,Snapshot.Part.copyOf(light));return Snapshot.fromParts(parts);
        }
    }
    public static Snapshot unpackBaseline(byte[] packed,RegistryAccess registries)throws IOException{
        var data=new FriendlyByteBuf(Unpooled.wrappedBuffer(packed));
        try{
            var parts=new TreeMap<Integer,Snapshot.Part>();
            var encoder=new CanonicalSectionEncoding();
            var metadata=data.readByteArray(Snapshot.MAX_BYTES);
            var in=Binary.input(metadata);
            in.readInt();in.readInt();in.readInt();
            int count=Binary.count(in,128);
            parts.put(0,Snapshot.Part.copyOf(metadata));parts.put(255,Snapshot.Part.copyOf(data.readByteArray(Snapshot.MAX_BYTES)));
            var factory=PalettedContainerFactory.create(registries);
            for(int n=1;n<=count;n++){
                var section=new LevelChunkSection(factory);
                section.read(data);parts.put(n,encoder.part(section));
            }
            if(data.isReadable())throw new IOException("trailing packed baseline");
            return Snapshot.fromParts(parts);
        }catch(RuntimeException error){throw new IOException("invalid packed baseline",error);}
        finally{data.release();}
    }
    public static Capture unlit(LevelChunk chunk) {
        return freeze(chunk,null);
    }
    public static Capture capture(LevelChunk chunk,LevelLightEngine lighting) {
        return freeze(chunk,java.util.Objects.requireNonNull(lighting));
    }
    private static Capture freeze(LevelChunk chunk,LevelLightEngine lighting) {
        var sections=Arrays.stream(chunk.getSections()).map(LevelChunkSection::copy).toArray(LevelChunkSection[]::new);
        if(sections.length>128)throw new IllegalArgumentException("unsupported dimension height");
        var heights=new EnumMap<Heightmap.Types,long[]>(Heightmap.Types.class);
        for(var e:chunk.getHeightmaps())if(e.getKey().sendToClient())heights.put(e.getKey(),e.getValue().getRawData().clone());
        var entities=new ArrayList<BlockEntityData>();
        for(var e:chunk.getBlockEntities().entrySet()) {
            var pos=e.getKey();var entity=e.getValue();
            entities.add(new BlockEntityData((pos.getX()&15)<<4|pos.getZ()&15,pos.getY(),BuiltInRegistries.BLOCK_ENTITY_TYPE.getId(entity.getType()),entity.getUpdateTag(chunk.getLevel().registryAccess()).copy()));
        }
        entities.sort(Comparator.comparingInt(BlockEntityData::y).thenComparingInt(BlockEntityData::packedXZ));
        if(lighting==null)return new Capture(chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),sections,heights,List.copyOf(entities),new byte[6]);
        var light=new FriendlyByteBuf(Unpooled.buffer());
        try {
            new ClientboundLightUpdatePacketData(chunk.getPos(),lighting,null,null).write(light);
            byte[] bytes=new byte[light.readableBytes()];light.readBytes(bytes);
            return new Capture(chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),sections,heights,List.copyOf(entities),bytes);
        } finally {light.release();}
    }
    /** Freeze a stable pre-simulation proto chunk without promoting it or registering entities. */
    public static Capture pristine(ProtoChunk chunk,net.minecraft.server.level.ServerLevel level) {
        var sections=Arrays.stream(chunk.getSections()).map(LevelChunkSection::copy).toArray(LevelChunkSection[]::new);
        if(sections.length>128)throw new IllegalArgumentException("unsupported dimension height");
        var heights=new EnumMap<Heightmap.Types,long[]>(Heightmap.Types.class);
        for(var e:chunk.getHeightmaps())if(e.getKey().sendToClient())heights.put(e.getKey(),e.getValue().getRawData().clone());
        var entities=new ArrayList<BlockEntityData>();
        for(var pos:chunk.getBlockEntitiesPos()) {
            var state=chunk.getBlockState(pos);
            var existing=chunk.getBlockEntities().get(pos);
            var tag=existing==null?chunk.getBlockEntityNbts().get(pos):existing.saveWithFullMetadata(level.registryAccess());
            if(tag==null)continue;
            net.minecraft.world.level.block.entity.BlockEntity entity;
            if("DUMMY".equals(tag.getStringOr("id","")))
                entity=state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock block?block.newBlockEntity(pos,state):null;
            else entity=net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos,state,tag.copy(),level.registryAccess());
            if(entity==null||!entity.getType().isValid(state))continue;
            // The detached clone can read registry context, but is never added to a level,
            // ticker, listener, or the authoritative proto chunk's mutable entity maps.
            entity.setLevel(level);
            entities.add(new BlockEntityData((pos.getX()&15)<<4|pos.getZ()&15,pos.getY(),BuiltInRegistries.BLOCK_ENTITY_TYPE.getId(entity.getType()),entity.getUpdateTag(level.registryAccess()).copy()));
        }
        entities.sort(Comparator.comparingInt(BlockEntityData::y).thenComparingInt(BlockEntityData::packedXZ));
        return new Capture(chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),sections,heights,List.copyOf(entities),new byte[6]);
    }
    public static ClientboundLevelChunkWithLightPacket packet(Snapshot snapshot,RegistryAccess registries,int expectedX,int expectedZ,int expectedMinSection,int expectedSections) throws IOException {
        return packet(snapshot,registries,expectedX,expectedZ,expectedMinSection,expectedSections,null);
    }
    public static ClientboundLevelChunkWithLightPacket packet(Snapshot snapshot,RegistryAccess registries,int expectedX,int expectedZ,int expectedMinSection,int expectedSections,Installable generated) throws IOException {
        byte[] metadata=snapshot.part(0), light=snapshot.part(255);
        if(metadata==null||light==null)throw new IOException("missing metadata/light");
        var meta=Binary.input(metadata);
        int x=meta.readInt(),z=meta.readInt(),min=meta.readInt(),count=Binary.count(meta,128);
        if(x!=expectedX||z!=expectedZ||min!=expectedMinSection||count!=expectedSections||snapshot.keys().size()!=count+2)throw new IOException("chunk context/layout mismatch");
        var heights=new EnumMap<Heightmap.Types,long[]>(Heightmap.Types.class);
        int hn=Binary.count(meta,Heightmap.Types.values().length);
        for(int i=0;i<hn;i++) {
            int ordinal=meta.readInt();if(ordinal<0||ordinal>=Heightmap.Types.values().length)throw new IOException("heightmap type");
            var type=Heightmap.Types.values()[ordinal];if(!type.sendToClient()||heights.containsKey(type))throw new IOException("heightmap duplicate/type");
            int n=Binary.count(meta,256);long[] values=new long[n];for(int j=0;j<n;j++)values[j]=meta.readLong();heights.put(type,values);
        }
        int bn=Binary.count(meta,65536);var blockEntities=new ArrayList<BlockEntityData>(bn);
        for(int i=0;i<bn;i++) {
            int packed=meta.readInt(),y=meta.readInt(),type=meta.readInt();
            if(packed<0||packed>255||y<min*16||y>=(min+count)*16||type<0||type>=BuiltInRegistries.BLOCK_ENTITY_TYPE.size())throw new IOException("block entity bounds");
            var tag=CanonicalNbt.decode(Binary.bytes(meta,2*1024*1024));if(!(tag instanceof CompoundTag compound))throw new IOException("block entity tag");
            blockEntities.add(new BlockEntityData(packed,y,type,compound));
        }
        Binary.end(meta);
        var encodedSections=new FriendlyByteBuf(Unpooled.buffer());
        var wire=new RegistryFriendlyByteBuf(Unpooled.buffer(),registries);
        try {
            PalettedContainerFactory factory=null;
            for(int i=0;i<count;i++) {
                // Equality of canonical fields, not a hash alone, guards every reuse.
                // Changed sections take the original validated reconstruction path.
                if(generated!=null&&i<generated.sections.length&&snapshot.samePart(generated.snapshot,i+1))
                    encodedSections.writeBytes(generated.sections[i]);
                else {
                    if(factory==null)factory=PalettedContainerFactory.create(registries);
                    section(snapshot.part(i+1),registries,factory).write(encodedSections);
                }
            }
            wire.writeInt(x);wire.writeInt(z);
            wire.writeVarInt(heights.size());
            for(var e:heights.entrySet()) {Heightmap.Types.STREAM_CODEC.encode(wire,e.getKey());wire.writeLongArray(e.getValue());}
            wire.writeVarInt(encodedSections.readableBytes());wire.writeBytes(encodedSections);
            wire.writeVarInt(blockEntities.size());
            for(var e:blockEntities) {wire.writeByte(e.packedXZ);wire.writeShort(e.y);wire.writeVarInt(e.type);wire.writeNbt(e.tag.isEmpty()?null:e.tag);}
            wire.writeBytes(light);
            var packet=ClientboundLevelChunkWithLightPacket.STREAM_CODEC.decode(wire);
            if(wire.isReadable())throw new IOException("extra packet bytes");return packet;
        } catch(RuntimeException e){throw new IOException("invalid chunk snapshot",e);}
        finally {encodedSections.release();wire.release();}
    }
    /** These containers are private and unpublished throughout construction. */
    static LevelChunkSection section(byte[] bytes,RegistryAccess registries)throws IOException {
        return section(bytes,registries,PalettedContainerFactory.create(registries));
    }
    private static LevelChunkSection section(byte[] bytes,RegistryAccess registries,PalettedContainerFactory factory)throws IOException {
        if(bytes==null||bytes.length<4096*4)throw new IOException("short section");
        var blockIds=java.nio.ByteBuffer.wrap(bytes);
        int last=blockIds.getInt(0);
        var state=last<0?null:Block.BLOCK_STATE_REGISTRY.byId(last);
        if(state==null)throw new IOException("unknown block state");
        var initial=state;
        var states=new PalettedContainer<>(initial,factory.blockStatesStrategy());
        if(Arrays.mismatch(bytes,0,4095*4,bytes,4,4096*4)!=-1){
            for(int i=1;i<4096;i++){
                int id=blockIds.getInt(i*4);
                if(id!=last){
                    state=id<0?null:Block.BLOCK_STATE_REGISTRY.byId(id);
                    if(state==null)throw new IOException("unknown block state");
                    last=id;
                }
                if(state!=initial)states.getAndSetUnchecked(i&15,i>>>8,(i>>>4)&15,state);
            }
        }
        var biomeRegistry=registries.lookupOrThrow(Registries.BIOME);
        var in=Binary.input(bytes);
        in.skipNBytes(4096*4);
        int previous=-1,length=0;
        Holder<net.minecraft.world.level.biome.Biome> biome=null;
        PalettedContainer<Holder<net.minecraft.world.level.biome.Biome>> biomes=null;
        for(int i=0;i<64;i++){
            int offset=bytes.length-in.available();
            if(previous>=0&&in.available()>=length&&Arrays.equals(bytes,previous,previous+length,bytes,offset,offset+length)){
                in.skipNBytes(length);
            }else{
                String name=Binary.string(in,256);
                var key=net.minecraft.resources.ResourceKey.create(Registries.BIOME,Identifier.parse(name));
                biome=biomeRegistry.getOrThrow(key);
                previous=offset;length=bytes.length-in.available()-offset;
            }
            if(i==0)biomes=new PalettedContainer<>(biome,factory.biomeStrategy());
            else if(biome!=biomes.get(0,0,0))biomes.getAndSetUnchecked(i&3,i>>>4,(i>>>2)&3,biome);
        }
        Binary.end(in);return new LevelChunkSection(states,biomes);
    }
    public static byte[] wire(ClientboundLevelChunkWithLightPacket packet,RegistryAccess registries) {
        var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),registries);
        try {GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(registries)).codec().encode(buffer,packet);byte[] result=new byte[buffer.readableBytes()];buffer.readBytes(result);return result;}
        finally{buffer.release();}
    }
}
