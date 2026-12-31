package com.abto.server.mixin;
import com.abto.server.ServerPrewarm;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(PlayerList.class)
public abstract class PrewarmPlayerDataMixin {
    @Inject(method="loadPlayerData",at=@At("RETURN"))
    private void abto$prewarm(NameAndId player,CallbackInfoReturnable<Optional<CompoundTag>> ci){ServerPrewarm.playerData(player,ci.getReturnValue());}
}
