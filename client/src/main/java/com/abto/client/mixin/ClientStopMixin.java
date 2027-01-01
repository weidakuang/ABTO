package com.abto.client.mixin;

import com.abto.client.ClientRuntime;
import com.abto.client.GameMonitor;
import net.minecraft.client.gui.components.debug.DebugScreenEntryList;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Normal shutdown keeps the owner loop alive until private generation has drained. */
@Mixin(Minecraft.class)
public abstract class ClientStopMixin {
    @Unique private boolean abto$stopRequested;
    @Unique private boolean abto$stopReady;

    @Redirect(method="renderFrame",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/components/debug/DebugScreenEntryList;isCurrentlyEnabled(Lnet/minecraft/resources/Identifier;)Z"),require=0)
    private boolean abto$measureGpu(DebugScreenEntryList list, Identifier entry) {
        return list.isCurrentlyEnabled(entry) || (entry.equals(DebugScreenEntries.GPU_UTILIZATION)
            && GameMonitor.visible((Minecraft)(Object)this));
    }

    @Inject(method="stop",at=@At("HEAD"),cancellable=true)
    private void abto$drainBeforeStop(CallbackInfo ci){
        var mc=(Minecraft)(Object)this;
        if(!mc.isSameThread()){ci.cancel();mc.execute(mc::stop);return;}
        if(abto$stopReady)return;
        ci.cancel();
        if(abto$stopRequested)return;
        abto$stopRequested=true;
        ClientRuntime.prepareStop().whenComplete((v,error)->mc.execute(()->{
            if(error!=null)com.mojang.logging.LogUtils.getLogger().error("ABTO generation shutdown failed",error);
            else com.mojang.logging.LogUtils.getLogger().info("ABTO generation shutdown drained");
            abto$stopReady=true;
            mc.stop();
        }));
    }
}
