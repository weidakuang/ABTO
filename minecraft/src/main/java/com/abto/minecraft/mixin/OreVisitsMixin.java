package com.abto.minecraft.mixin;

import com.abto.minecraft.OreVisits;
import com.abto.minecraft.VeinRows;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.BitSet;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(OreFeature.class)
public abstract class OreVisitsMixin {
    @Redirect(method="doPlace",at=@At(value="NEW",target="(I)Ljava/util/BitSet;"),require=1,allow=1)
    private BitSet abto$visits(int size){
        return new OreVisits(size);
    }

    @Inject(method="doPlace",at=@At("HEAD"),cancellable=true,require=1)
    private void abto$rows(WorldGenLevel level,RandomSource random,OreConfiguration config,
            double xa,double xb,double za,double zb,double ya,double yb,
            int x0,int y0,int z0,int width,int height,CallbackInfoReturnable<Boolean> result){
        double reach=config.size/16.0+.5;
        if(!(Math.max(xa,xb)-x0+reach<32&&Math.max(za,zb)-z0+reach<32
              &&Math.max(ya,yb)-y0+reach<16&&Math.min(xa,xb)-x0>=reach
              &&Math.min(za,zb)-z0>=reach&&Math.min(ya,yb)-y0>=reach))return;
        var rows=VeinRows.acquire(level,config,width,height);
        if(rows!=null)result.setReturnValue(rows.place(level,random,config,xa,xb,za,zb,ya,yb,x0,y0,z0));
    }
}
