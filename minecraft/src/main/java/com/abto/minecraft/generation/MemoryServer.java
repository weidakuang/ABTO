package com.abto.minecraft.generation;

import java.io.*;
import java.net.Proxy;
import java.util.*;
import java.util.concurrent.Executor;
import net.minecraft.SystemReport;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.server.notifications.NotificationManager;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.permissions.*;
import net.minecraft.server.players.*;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.debugchart.SampleLogger;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.*;
import net.minecraft.core.registries.Registries;

/** Vanilla generation context on a private owner thread. Never starts a listener or game tick loop. */
public final class MemoryServer extends MinecraftServer {
    private record Decorated(ServerLevel level,long position){}
    private final Set<Decorated> decorated=new HashSet<>();
    /** Called on the private owner before releasing the ordered stage's dependency lease. */
    public void retainDecoration(ServerLevel level,ChunkPos pos){
        if(decorated.add(new Decorated(level,pos.pack())))
            level.getChunkSource().addTicket(new Ticket(com.abto.minecraft.WorldgenRules.decorationTicket(),ChunkLevel.byStatus(net.minecraft.world.level.chunk.status.ChunkStatus.FEATURES)),pos);
    }
    public int decoratedChunks(){return decorated.size();}
    private boolean pumping;
    @Override protected boolean shouldRunAllTasks(){return pumping||super.shouldRunAllTasks();}
    /** Advance native continuations even between batches; never tick a world or an entity. */
    public void pump(){
        pumping=true;
        try{long deadline=System.nanoTime()+2_000_000L;for(int n=0;n<128&&System.nanoTime()<deadline&&pollTask();n++){} }
        finally{pumping=false;}
    }
    private static final LevelLoadListener QUIET=new LevelLoadListener(){
        public void start(Stage s,int n){}public void update(Stage s,int n,int total){}public void finish(Stage s){}
        public void updateFocus(ResourceKey<Level> d,ChunkPos p){}
    };
    private final boolean pristine;
    private final Executor generationWorkers;
    private static final boolean NATIVE_CANDIDATE_LOADS = Boolean.getBoolean("abto.nativeCandidateLoads");

    public static boolean freshRelief(ServerLevel level) {
        return !NATIVE_CANDIDATE_LOADS && level.getServer() instanceof MemoryServer memory && memory.pristine
            && level.getChunkSource().getGenerator() instanceof com.abto.minecraft.ReliefGenerator;
    }
    public Executor generationWorkers() { return generationWorkers; }
    public boolean pristineOnly(){return pristine;}
    public MemoryServer(LevelStorageSource.LevelStorageAccess storage,PackRepository packs,WorldStem stem,Executor workers) {
        this(storage,packs,stem,workers,false);
    }
    MemoryServer(LevelStorageSource.LevelStorageAccess storage,PackRepository packs,WorldStem stem,Executor workers,boolean pristine) {
        super(Thread.currentThread(),storage,packs,stem,Optional.empty(),Proxy.NO_PROXY,DataFixers.getDataFixer(),
            new Services(null,null,null,null,null),QUIET,false,new NotificationManager());
        this.pristine=pristine;
        this.generationWorkers=workers;
        setPlayerList(new PlayerList(this,stem.registries(),playerDataStorage,notificationManager()){});
        getPlayerList().setViewDistance(2);getPlayerList().setSimulationDistance(0);setAutoSave(false);
        var dimensions=registryAccess().lookupOrThrow(Registries.LEVEL_STEM);
        var data=getWorldData().overworldData();
        for(var key:List.of(LevelStem.OVERWORLD,LevelStem.NETHER,LevelStem.END)) {
            var dimension=dimensions.getValue(key);if(dimension==null)continue;
            var levelKey=Registries.levelStemToLevel(key);
            var level=new ServerLevel(this,workers,storage,data,levelKey,dimension,false,
                BiomeManager.obfuscateSeed(getWorldGenSettings().options().seed()),List.of(),false);
            forgeGetWorldMap().put(levelKey,level);
        }
    }
    public void release()throws IOException {
        // Finish native stage continuations while their dependency tickets still exist.
        // Closing a chunk source first would turn an intentional shutdown into a generation error.
        pump();managedBlock(()->com.abto.minecraft.C2meGeneration.inFlight(this)==0);
        IOException failure=null;
        for(var level:getAllLevels())try{level.close();}catch(IOException e){failure=e;}
        forgeGetWorldMap().clear();getDataStorage().close();
        decorated.clear();
        if(failure!=null)throw failure;
    }
    @Override protected boolean initServer(){throw new UnsupportedOperationException("candidate generation only");}
    @Override public LevelBasedPermissionSet operatorUserPermissions(){return LevelBasedPermissionSet.ALL;}
    @Override public PermissionSet getFunctionCompilationPermissions(){return LevelBasedPermissionSet.ALL;}
    @Override public boolean shouldRconBroadcast(){return false;}
    @Override protected SampleLogger getTickTimeLogger(){return null;}
    @Override public boolean isTickTimeLoggingEnabled(){return false;}
    @Override public SystemReport fillServerSystemReport(SystemReport r){return r;}
    @Override public boolean isDedicatedServer(){return false;}
    @Override public int getRateLimitPacketsPerSecond(){return 0;}
    @Override public int getMaxPlayers(){return 0;}
    @Override public int getCommandSpamThresholdSeconds(){return 0;}
    @Override public int getChatSpamThresholdSeconds(){return 0;}
    @Override public boolean useNativeTransport(){return false;}
    @Override public boolean isPublished(){return false;}
    @Override public boolean shouldInformAdmins(){return false;}
    @Override public boolean isSingleplayerOwner(NameAndId id){return false;}
}
