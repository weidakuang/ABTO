package com.abto.client;

import com.abto.core.*;
import com.abto.minecraft.*;
import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.client.mixin.ConfigurationProfileAccessor;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

/** Login overlap only: no terrain may be installed or proved on this channel. */
public final class ClientPrewarm {
    private static Session session;
    private static Connection configured;
    private static java.util.concurrent.CompletableFuture<Void> retiring=java.util.concurrent.CompletableFuture.completedFuture(null);
    private ClientPrewarm(){}
    public static void register(){
        PrewarmNetwork.register((message,context)->{
            var connection=context.getConnection();
            var listener=connection.getPacketListener();
            UUID player=listener instanceof ConfigurationProfileAccessor profile?profile.abto$profile().id():null;
            Minecraft.getInstance().execute(()->begin(connection,player));
        },(message,context)->Minecraft.getInstance().execute(()->{
            if(ClientRuntime.stopping())return;
            var s=session;
            if(s==null||s.connection!=context.getConnection()){context.getConnection().disconnect(Component.literal("ABTO: unexpected prewarm channel"));return;}
            if(!s.closed)s.pipe.receive(message.bytes());
        }));
    }
    private static void begin(Connection connection,UUID player){
        if(ClientRuntime.stopping())return;
        if(!connection.isConnected())return;
        if(session!=null&&session.connection==connection){connection.disconnect(Component.literal("ABTO: repeated prewarm start"));return;}
        boolean ready=configured==connection;close();if(ready)configured=connection;
        if(player==null){connection.disconnect(Component.literal("ABTO: prewarm outside configuration"));return;}
        C2meGeneration.start();
        try{session=new Session(connection,player);if(configured==connection)session.registriesReady.complete(null);session.pipe.start();}
        catch(Exception error){C2meGeneration.stop();connection.disconnect(Component.literal("ABTO: cannot read the server address or trust record. Check config/abto/trusted-servers."));}
    }
    public static void tick(){
        var s=session;
        if(s==null||s.closed)return;
        if(!s.connection.isConnected())s.close();
        else if(System.nanoTime()>s.deadline)s.fail(new java.util.concurrent.TimeoutException("prewarm deadline"));
    }
    public static void close(){if(session!=null){session.close();session=null;}configured=null;}
    public static void configured(Connection connection){configured=connection;var s=session;if(s!=null&&s.connection==connection&&!s.closed)s.registriesReady.complete(null);}
    /** A new configuration must not rewrite shared tags while an old world drains. */
    public static void retire(MemoryGeneration generation){
        generation.close();var done=generation.terminated();
        retiring=java.util.concurrent.CompletableFuture.allOf(retiring,done);
        done.whenComplete((v,error)->C2meGeneration.stop());
    }
    /** Owner-thread snapshot; callers cannot cancel the shared retirement barrier. */
    public static java.util.concurrent.CompletableFuture<Void> retirement(){return retiring.thenApply(v->null);}
    public static boolean awaitRetirement(Connection connection,Runnable retry){
        if(retiring.isDone()){retiring.join();return true;}
        retiring.whenComplete((v,error)->Minecraft.getInstance().execute(()->{
            if(!connection.isConnected())return;
            if(error!=null)connection.disconnect(Component.literal("ABTO: previous generation did not close safely"));else retry.run();
        }));
        return false;
    }
    /** Only pinned/authenticated, compatible initial logins may start generation early. */
    public static void prepare(Connection connection){
        var s=session;var mc=Minecraft.getInstance();
        if(s==null||s.closed||s.config==null||s.connection!=connection||!connection.isConnected()
            ||s.registriesReady.isDone()||mc.level!=null||mc.getSingleplayerServer()!=null)return;
        try{
            if(ClientRuntime.PREFER_FULL||!awaitRetirement(connection,()->prepare(connection)))return;
            if(connection.getPacketListener() instanceof ConfigurationPreload preload&&preload.abto$prepareRegistries()){
                s.registriesReady.complete(null);Measurements.pipeline("prewarm_registries_ready",s.started);
            }
        }catch(Exception error){s.fail(error);}
    }
    public static MemoryGeneration take(Connection connection,Protocol.Config play){
        var s=session;if(s==null||s.closed||s.connection!=connection)return null;
        MemoryGeneration result=null;
        if(s.config!=null&&Prewarm.canAdopt(s.config,play)){result=s.generation;s.generation=null;}
        s.close(); // Retain a closed tombstone until disconnect: late TLS fragments are harmless.
        if(result!=null){Measurements.pipeline("prewarm_adopted",s.started);com.mojang.logging.LogUtils.getLogger().info("ABTO authenticated prewarm adopted");}
        return result;
    }
    /** The authenticated play reference may outlive prewarm generation, but never
     * the connection. The closed tombstone retains no prewarm key or world data.
     */
    public static Protocol.Config resolveConfiguration(Connection connection,Protocol.Config encoded)throws java.io.IOException {
        var s=session;
        return encoded.resolveGenerator(s!=null&&s.connection==connection?s.generatorBinding:null);
    }
    static EndpointTrust endpoint(Connection connection)throws Exception{
        var current=session;
        if(current!=null&&current.connection==connection)return current.trust;
        var server=connection.getPacketListener() instanceof com.abto.client.mixin.ServerDataAccessor source?source.abto$serverData():null;
        if(server==null)throw new java.io.IOException("ABTO requires a server address");
        var address=net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(server.ip);
        return new EndpointTrust(Minecraft.getInstance().gameDirectory.toPath().resolve("config/abto/trusted-servers"),address.getHost(),address.getPort());
    }
    static void confirm(EndpointTrust trust,ServiceProof.Challenge challenge)throws Exception{
        if(trust.confirm(challenge.verifiedKey()))
            com.mojang.logging.LogUtils.getLogger().info("ABTO first-use identity saved to {}",trust.file().getFileName());
    }
    private static final class Session implements AutoCloseable{
        final Connection connection;final UUID player;final WorkPools pools=new WorkPools("prewarm-client");final TlsPipe pipe;
        final long started=System.nanoTime(),deadline=started+TimeUnit.SECONDS.toNanos(30);
        final java.util.concurrent.CompletableFuture<Void> registriesReady=new java.util.concurrent.CompletableFuture<>();
        final EndpointTrust trust;
        final ServiceProof.Challenge challenge;
        void authorize(){pipe.send(challenge.request());}
        Protocol.Config config;Protocol.GeneratorBinding generatorBinding;MemoryGeneration generation;boolean closed,hint;
        Session(Connection connection,UUID player)throws Exception{
            this.connection=connection;this.player=player;
            try{trust=endpoint(connection);challenge=new ServiceProof.Challenge(ServiceProof.Phase.PREWARM);
                pipe=new TlsPipe(TlsContexts.endpoint(trust),true,pools.io,bytes->PrewarmNetwork.send(connection,bytes),message->Minecraft.getInstance().execute(()->{
                if(closed)return;try{message(message);}catch(Exception error){fail(error);}
            }),this::authorize,this::fail);}catch(Exception error){pools.close();throw error;}
        }
        void message(Frames.Message message)throws Exception{
            if(config==null){
                if(message.type()!=Frames.CONFIG||message.request()!=0)throw new IllegalStateException("prewarm configuration expected");
                var bytes=message.body();
                try{config=challenge.open(bytes);}finally{Arrays.fill(bytes,(byte)0);message.erase();}
                if(!config.player().equals(player)||!AbtoConfig.options().localGeneration()||!C2meGeneration.compatible()
                    ||!GenerationDescriptor.ordered(config.generator())||!MessageDigest.isEqual(config.fingerprint(),GenerationDescriptor.fingerprint(config.generator())))throw new IllegalStateException("prewarm account/generator mismatch");
                confirm(trust,challenge);
                generatorBinding=config.generatorBinding();
                if(ClientRuntime.PREFER_FULL){
                    pipe.send(new Frames.Message(Frames.HELLO,0,config.fingerprint()));
                    return;
                }
                generation=new MemoryGeneration(config.generator(),Minecraft.getInstance(),true,true,registriesReady);
                prepare(connection);
                if(closed)return;
                generation.warmUp().whenComplete((v,error)->{if(error!=null)fail(error);});
                pipe.send(new Frames.Message(Frames.HELLO,0,config.fingerprint()));
                Measurements.pipeline("prewarm_configured",started);return;
            }
            if(hint||message.type()!=Frames.OFFER||message.request()!=1)throw new IllegalStateException("invalid/repeated prewarm hint");
            var context=Prewarm.decode(config,message.body());
            if(!com.google.gson.JsonParser.parseString(config.generator()).getAsJsonObject().getAsJsonObject("dimensions").has(context.dimension()))throw new IllegalStateException("unknown prewarm dimension");
            hint=true;
            if(ClientRuntime.PREFER_FULL||ClientRuntime.hasConfirmedChunk(trust,config,context))return;
            // Keep only the bounded native RAM generation context. These chunks never
            // grant installation permission; play independently requests and verifies them.
            // Two same-host controls improved the nearby ring but delayed the first
            // chunk and did not consistently improve the full view. Keep expansion opt-in.
            int radius=Math.clamp(Integer.getInteger("abto.experimentalPrewarmRadius",0),0,3);
            boolean centerFirst=Boolean.getBoolean("abto.experimentalStagedPrewarm");
            // A bounded native working set does not occupy the 64 play-proof
            // subscriptions. Adoption may overlap unfinished generation safely.
            generation.prewarmRegion(context.dimension(),context.x(),context.z(),radius,centerFirst).whenComplete((unused,error)->{
                if(error!=null)fail(error);else Measurements.pipeline("prewarm_generated",started);
            });
            com.mojang.logging.LogUtils.getLogger().info("ABTO native prewarm radius: {}",radius);
            com.mojang.logging.LogUtils.getLogger().info("ABTO native prewarm center first: {}",centerFirst);
            Measurements.pipeline("prewarm_requested",started);
        }
        void fail(Throwable error){Minecraft.getInstance().execute(()->{if(closed)return;com.mojang.logging.LogUtils.getLogger().error("ABTO prewarm failed ({})",error instanceof java.security.SignatureException?"service authorization rejected":error.getClass().getSimpleName());close();connection.disconnect(Component.literal(trust.failure("ABTO: prewarm authentication/generation failed")));});}
        public void close(){
            if(closed)return;closed=true;challenge.close();generatorBinding=null;pipe.close();pools.close();
            if(generation!=null){retire(generation);generation=null;}else C2meGeneration.stop();
            registriesReady.complete(null);
            if(config!=null){config.destroy();config=null;}
        }
    }
}
