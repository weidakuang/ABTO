package com.abto.client;

import com.abto.minecraft.AbtoNetwork;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.common.Mod;

@Mod("abto")
public final class AbtoClient {
    public AbtoClient() {
        com.abto.minecraft.Distribution.verify("client");
        if(FMLEnvironment.dist!=Dist.CLIENT)throw new IllegalStateException("ABTO-0: client assembly cannot run on dedicated server");
        com.abto.minecraft.AbtoConfig.load();
        com.abto.minecraft.WorldgenRules.register();
        ClientRuntime.register();
        GameMonitor.register();
        Thread.ofPlatform().daemon().name("ABTO-address-init").start(()->
            java.util.Objects.requireNonNull(net.minecraft.client.multiplayer.resolver.ServerNameResolver.DEFAULT));
        net.minecraftforge.event.server.ServerAboutToStartEvent.BUS.addListener(e->{
            throw new IllegalStateException("ABTO-0: this client build requires its authorized dedicated server");
        });
    }
}
