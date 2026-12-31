package com.abto.server;

import com.abto.minecraft.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.server.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraft.server.level.ServerPlayer;

@Mod("abto")
public final class AbtoServer {
    public AbtoServer() {
        com.abto.minecraft.Distribution.verify("server");
        if(FMLEnvironment.dist!=Dist.DEDICATED_SERVER)throw new IllegalStateException("ABTO-0: server assembly requires dedicated server");
        DedicatedSettings.load();
        WorldgenRules.register();
        if(!FMLEnvironment.production&&Boolean.getBoolean("forge.gameTestServer")) {
            try {Class.forName("com.abto.gametest.TestRegistration").getMethod("register").invoke(null);}
            catch(ReflectiveOperationException e){throw new IllegalStateException("ABTO test registration failed",e);}
        }
        AbtoNetwork.register(ServerRuntime::receive);
        ServerPrewarm.register();
        ServerAboutToStartEvent.BUS.addListener(e->{ServerRuntime.start(e.getServer());C2meGeneration.start();});
        ServerStoppingEvent.BUS.addListener(e->ServerRuntime.stop());
        ServerStoppedEvent.BUS.addListener(e->ServerRuntime.generationStopped());
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(e->{if(e.getEntity() instanceof ServerPlayer p)ServerRuntime.join(p);});
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(e->{if(e.getEntity() instanceof ServerPlayer p)ServerRuntime.leave(p);});
        net.minecraftforge.event.OnDatapackSyncEvent.BUS.addListener(e->{if(e.getPlayer()==null)ServerRuntime.resourcesReloaded();});
        TickEvent.ServerTickEvent.Post.BUS.addListener(e->{ServerRuntime.tick();Measurements.serverTick(e.server().getAverageTickTimeNanos());});
    }
}
