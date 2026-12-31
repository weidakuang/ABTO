package com.abto.minecraft.mixin;

import com.abto.minecraft.generation.CandidateReloadScope;
import net.minecraft.server.ReloadableServerResources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import net.minecraft.core.Registry;
import java.util.List;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ReloadableServerResources.class)
public abstract class CandidateReloadMixin {
    @Shadow @Final private List<Registry.PendingTags<?>> postponedTags;
    @Inject(method="updateComponentsAndStaticRegistryTags",at=@At("HEAD"),cancellable=true)
    private void abto$keepConnectedRegistries(CallbackInfo ci){
        if(CandidateReloadScope.active()){
            ci.cancel();
            if(!CandidateReloadScope.deferred()){CandidateReloadScope.requireOpen();postponedTags.forEach(CandidateReloadMixin::abto$bindPrivateTags);}
        }
    }
    private static <T> void abto$bindPrivateTags(Registry.PendingTags<T> pending) {
        pending.lookup().listTags().forEach(tag->{
            var values=pending.getPending(tag.key());
            if(tag.isBound()) {
                if(!tag.stream().toList().equals(values))throw new IllegalStateException("candidate would change a bound static tag");
            } else tag.bind(values);
        });
    }
}
