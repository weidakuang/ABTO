package com.abto.server;
import com.abto.core.*;
import com.abto.minecraft.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.*;
import net.minecraft.server.players.NameAndId;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.util.ProblemReporter;
import net.minecraftforge.event.network.GatherLoginConfigurationTasksEvent;

/** An independent authenticated hint channel. Play proofs and keys are negotiated afresh. */
public final class ServerPrewarm {
    private static final Map<Connection,Session> sessions=new ConcurrentHashMap<>();
    private ServerPrewarm(){}
    public static void register(){
        PrewarmNetwork.register((m,c)->c.getConnection().disconnect(Component.literal("ABTO: invalid prewarm direction")),(m,c)->{
            var s=sessions.get(c.getConnection());if(s==null){c.getConnection().disconnect(Component.literal("ABTO: unexpected prewarm record"));return;}s.pipe.receive(m.bytes());
        });
        GatherLoginConfigurationTasksEvent.BUS.addListener(event->event.addTask(new ConfigurationTask(){
            public Type type(){return new Type("abto:prewarm");}
            public void start(java.util.function.Consumer<net.minecraft.network.protocol.Packet<?>> sender){begin(event.getConnection());}
            public boolean tick(){return true;}
        }));
    }
    private static void begin(Connection connection){
        var server=ServerRuntime.server();
        if(server==null||!(connection.getPacketListener() instanceof ServerConfigurationPacketListenerImpl listener))return;
        // Configuration precedes vanilla's final login check. Repeat that authorization
        // BEFORE exporting any generator data, and keep vanilla's later check intact.
        var profile=listener.getOwner();var name=new NameAndId(profile);
        var denial=server.getPlayerList().canPlayerLogin(connection.getRemoteAddress(),name);
        if(denial!=null){connection.disconnect(denial);return;}
        if(!ServerRuntime.authorized(server,name)){
            connection.disconnect(Component.translatable("multiplayer.disconnect.not_whitelisted"));return;
        }
        if(sessions.values().stream().filter(s->!s.closed).count()>=32)return;
        var s=new Session(server,connection,name.id());var previous=sessions.put(connection,s);if(previous!=null)previous.close();
        s.pipe.start();PrewarmNetwork.start(connection);
    }
    /** Observes the existing native load; does not read player files a second time. */
    public static void playerData(NameAndId name,Optional<CompoundTag> data){
        var server=ServerRuntime.server();if(server==null)return;
        var interested=sessions.values().stream().filter(s->!s.closed&&s.player.equals(name.id())&&!s.hintSet).toList();if(interested.isEmpty())return;
        try(var reporter=new ProblemReporter.ScopedCollector(com.mojang.logging.LogUtils.getLogger())){
            var saved=data.flatMap(tag->TagValueInput.create(reporter,server.registryAccess(),tag).read(ServerPlayer.SavedPosition.MAP_CODEC)).orElse(ServerPlayer.SavedPosition.EMPTY);
            var respawn=server.getWorldData().overworldData().getRespawnData();
            var level=saved.dimension().map(server::getLevel).orElseGet(()->{var value=server.getLevel(respawn.dimension());return value==null?server.overworld():value;});
            var pos=saved.position().map(net.minecraft.core.BlockPos::containing).orElse(respawn.pos());
            var chunk=net.minecraft.world.level.ChunkPos.containing(pos);
            for(var s:interested){s.hintSet=true;s.dimension=level.dimension().identifier().toString();s.x=chunk.x();s.z=chunk.z();
                WorldgenPriorities.updateReadyToSend(s,level,List.of(chunk.pack()),chunk.x(),chunk.z());
                s.sendHint();}
        }
    }
    public static void joined(Connection connection){var s=sessions.get(connection);if(s!=null){s.joined=true;WorldgenPriorities.remove(s);}}
    /** Wait asynchronously for the prewarm receipt, so the play channel never
     * races it with a second full descriptor. No world/server thread blocks.
     */
    static CompletableFuture<byte[]> playConfiguration(Connection connection,Protocol.Config play){
        var s=sessions.get(connection);
        if(s==null){
            com.mojang.logging.LogUtils.getLogger().info("ABTO play generator configuration: full descriptor without prewarm");
            return CompletableFuture.completedFuture(play.encode());
        }
        return s.generatorReceived.thenApply(binding->{
            var encoded=play.encodeReference(binding);
            com.mojang.logging.LogUtils.getLogger().info("ABTO play generator configuration: authenticated reference");
            return encoded;
        });
    }
    static List<AuthorityResidency.View> residencyViews(){
        var result=new ArrayList<AuthorityResidency.View>();
        for(var s:sessions.values())if(!s.closed&&!s.joined&&s.hintSet&&s.connection.isConnected()){
            var level=s.server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.Identifier.parse(s.dimension)));
            if(level!=null)result.add(new AuthorityResidency.View(level,s.x,s.z,Math.clamp(s.server.getPlayerList().getViewDistance(),2,32)+AuthorityResidency.HALO));
        }
        return result;
    }
    public static void tick(){for(var s:List.copyOf(sessions.values())){
        if(!s.connection.isConnected()){sessions.remove(s.connection,s);s.close();continue;}
        s.inbound.nextTick();if(!s.closed&&(s.joined&&s.hello||System.nanoTime()>s.deadline))s.close();
    }}
    public static void stop(){sessions.values().forEach(Session::close);sessions.clear();}
    private static final class Session implements AutoCloseable {
        final MinecraftServer server;final Connection connection;final UUID player;final TlsPipe pipe;final OwnerMailbox<Frames.Message> inbound;
        final long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
        final CompletableFuture<Protocol.GeneratorBinding> generatorReceived=new CompletableFuture<>();
        Protocol.Config config;volatile boolean closed;boolean hello,hintSet,hintSent,joined;String dimension;int x,z;
        Session(MinecraftServer server,Connection connection,UUID player){
            this.server=server;this.connection=connection;this.player=player;
            inbound=new OwnerMailbox<>(16,8,server,this::message,this::fail);
            pipe=new TlsPipe(ServerRuntime.identity(),false,ServerRuntime.pools().io,bytes->PrewarmNetwork.send(connection,bytes),inbound::submit,()->{},this::fail);
        }
        void opened(byte[] challenge){if(closed)return;
            if(!(connection.getPacketListener() instanceof ServerConfigurationPacketListenerImpl listener)
                ||!player.equals(listener.getOwner().id())||!ServerRuntime.authorized(server,new NameAndId(listener.getOwner()))){
                connection.disconnect(Component.translatable("multiplayer.disconnect.not_whitelisted"));close();return;
            }
            if(!GenerationDescriptor.supported(server))throw new IllegalStateException("unsupported generation");
            String descriptor=com.abto.minecraft.AuthorityDescriptor.of(server);
            config=new Protocol.Config(UUID.randomUUID(),player,ServerRuntime.worldId(),Proof.randomKey(),GenerationDescriptor.fingerprint(descriptor),descriptor);
            ServerRuntime.deliverConfig(pipe,ServiceProof.Phase.PREWARM,challenge,config.encode());
            com.mojang.logging.LogUtils.getLogger().info("ABTO generator descriptor sent once during prewarm");
        }
        void message(Frames.Message message)throws java.io.IOException{
            if(closed)return;
            if(config==null){opened(AuthorityIssuer.requireChallenge(message));return;}
            if(hello||message.type()!=Frames.HELLO||message.request()!=0||!java.security.MessageDigest.isEqual(config.fingerprint(),message.body())){fail(new IllegalStateException("invalid prewarm hello"));return;}
            hello=true;generatorReceived.complete(config.generatorBinding());sendHint();
        }
        void sendHint(){if(closed||!hello||!hintSet||hintSent)return;hintSent=true;pipe.send(new Frames.Message(Frames.OFFER,1,Prewarm.encode(config,dimension,x,z)));}
        void fail(Throwable error){server.execute(()->{if(closed)return;com.mojang.logging.LogUtils.getLogger().error("ABTO prewarm authentication failed",error);close();connection.disconnect(Component.literal("ABTO: prewarm authentication failed"));});}
        public void close(){if(closed)return;closed=true;WorldgenPriorities.remove(this);generatorReceived.completeExceptionally(new IllegalStateException("prewarm closed before generator receipt"));inbound.close();pipe.close();if(config!=null){config.destroy();config=null;}dimension=null;}
    }
}
