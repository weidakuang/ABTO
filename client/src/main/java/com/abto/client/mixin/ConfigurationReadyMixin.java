package com.abto.client.mixin;
import com.abto.client.ClientPrewarm;
import com.abto.client.ConfigurationPreload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import net.minecraft.server.packs.resources.ResourceProvider;
import java.util.function.Function;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ClientConfigurationPacketListenerImpl.class)
public abstract class ConfigurationReadyMixin extends ClientCommonPacketListenerImpl implements ConfigurationPreload {
    @Shadow @Final private RegistryAccess.Frozen receivedRegistries;
    @Shadow @Final private RegistryDataCollector registryDataCollector;
    @Shadow private <T> T runWithResources(Function<ResourceProvider,T> operation){throw new AssertionError();}
    @Unique private boolean abto$tagsReceived;
    @Unique private boolean abto$prepared;
    @Unique private RegistryAccess.Frozen abto$registries;
    @Unique private boolean abto$waitingForRetirement;

    protected ConfigurationReadyMixin(Minecraft minecraft,Connection connection,CommonListenerCookie cookie){super(minecraft,connection,cookie);}

    @Inject(method="handleConfigurationFinished",at=@At("HEAD"),cancellable=true)
    private void abto$drainPreviousWorld(ClientboundFinishConfigurationPacket packet,CallbackInfo ci){
        if(!minecraft.packetProcessor().isSameThread())return;
        if(abto$waitingForRetirement){ci.cancel();return;}
        if(!ClientPrewarm.awaitRetirement(connection,()->{
            abto$waitingForRetirement=false;
            if(connection.getPacketListener()==(Object)this)((ClientConfigurationPacketListenerImpl)(Object)this).handleConfigurationFinished(packet);
        })){abto$waitingForRetirement=true;ci.cancel();}
    }

    @Inject(method="handleUpdateTags",at=@At("HEAD"))
    private void abto$guardTags(ClientboundUpdateTagsPacket packet,CallbackInfo ci){abto$guardPrepared();}
    @Inject(method="handleRegistryData",at=@At("HEAD"))
    private void abto$guardData(ClientboundRegistryDataPacket packet,CallbackInfo ci){abto$guardPrepared();}
    @Unique private void abto$guardPrepared(){
        if(minecraft.packetProcessor().isSameThread()&&abto$prepared)
            throw new IllegalStateException("ABTO: registry data changed after authenticated prewarm");
    }
    @Inject(method="handleUpdateTags",at=@At("RETURN"))
    private void abto$receivedTags(ClientboundUpdateTagsPacket packet,CallbackInfo ci){
        abto$tagsReceived=true;ClientPrewarm.prepare(connection);
    }
    @Override public boolean abto$prepareRegistries(){
        if(!minecraft.isSameThread()||connection.getPacketListener()!=(Object)this||connection.isMemoryConnection()
            ||!abto$tagsReceived||abto$prepared||minecraft.level!=null||minecraft.getSingleplayerServer()!=null)return false;
        // Native SynchronizeRegistriesTask sends tags after all registry data. Use
        // its original loader, and retain the result until FinishConfiguration;
        // a second tag/component commit would race private world generation.
        abto$registries=runWithResources(provider->registryDataCollector.collectGameRegistries(provider,receivedRegistries,false));
        abto$prepared=true;
        return true;
    }
    @Redirect(method="lambda$handleConfigurationFinished$0",at=@At(value="INVOKE",target="Lnet/minecraft/client/multiplayer/RegistryDataCollector;collectGameRegistries(Lnet/minecraft/server/packs/resources/ResourceProvider;Lnet/minecraft/core/RegistryAccess$Frozen;Z)Lnet/minecraft/core/RegistryAccess$Frozen;"),require=1,allow=1)
    private RegistryAccess.Frozen abto$reuseRegistries(RegistryDataCollector collector,ResourceProvider resources,RegistryAccess.Frozen original,boolean synchronizedOnly){
        if(!abto$prepared)return collector.collectGameRegistries(resources,original,synchronizedOnly);
        if(collector!=registryDataCollector||original!=receivedRegistries||synchronizedOnly||abto$registries==null)
            throw new IllegalStateException("ABTO: configuration preload context changed");
        var result=abto$registries;abto$registries=null;return result;
    }
    @Inject(method="handleConfigurationFinished",at=@At("RETURN"))
    private void abto$ready(ClientboundFinishConfigurationPacket packet,CallbackInfo ci){
        if(abto$waitingForRetirement)return;
        var listener=Minecraft.getInstance().getConnection();
        if(listener!=null)ClientPrewarm.configured(listener.getConnection());
    }
}
