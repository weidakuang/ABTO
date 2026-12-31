/*
 * The MIT License (MIT)
 *
 * Copyright (c) 2021-2026 ishland
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */

package com.abto.minecraft.mixin;

import java.util.List;
import com.abto.minecraft.SurfaceSequence;
import com.google.common.collect.ImmutableList;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** C2ME 276cf8d array iteration, restricted to the immutable lists used by native construction. */
@Mixin(targets="net.minecraft.world.level.levelgen.SurfaceRules$SequenceRule")
public abstract class SurfaceSequenceMixin {
    @Shadow @Final private List<?> rules;
    @Unique private SurfaceSequence abto$rules;
    @Inject(method="<init>",at=@At("RETURN"))
    private void abto$freezeIteration(CallbackInfo ci){if(rules instanceof ImmutableList<?>)abto$rules=new SurfaceSequence(rules);}
    @Inject(method="tryApply",at=@At("HEAD"),cancellable=true)
    private void abto$arrayTraversal(int x,int y,int z,CallbackInfoReturnable<BlockState> ci){
        if(abto$rules!=null)ci.setReturnValue(abto$rules.apply(x,y,z));
    }
}
