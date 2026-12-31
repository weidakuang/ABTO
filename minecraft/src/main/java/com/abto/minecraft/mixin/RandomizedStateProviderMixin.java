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

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.feature.stateproviders.*;
import org.spongepowered.asm.mixin.*;

/** C2ME 276cf8d: validate and use the same local property, even if another worker updates the cache. */
@Mixin(RandomizedIntStateProvider.class)
public abstract class RandomizedStateProviderMixin {
    @Shadow private IntegerProperty property;
    @Shadow @Final private BlockStateProvider source;
    @Shadow @Final private String propertyName;
    @Shadow @Final private IntProvider values;
    @Shadow private static IntegerProperty findProperty(BlockState state,String name){throw new AssertionError();}

    @Unique
    private IntegerProperty abto$selectProperty(BlockState state){
        IntegerProperty selected=this.property;
        if(selected==null||!state.hasProperty(selected)){
            selected=findProperty(state,this.propertyName);
            if(selected!=null)this.property=selected;
        }
        return selected;
    }

    /** @author ishland, ABTO contributors
     * @reason Prevent a different block's property being substituted between validation and use. */
    @Overwrite
    public BlockState getState(WorldGenLevel level,RandomSource random,BlockPos pos){
        BlockState unmodified=source.getState(level,random,pos);
        IntegerProperty selected=abto$selectProperty(unmodified);
        return selected==null?unmodified:unmodified.setValue(selected,values.sample(random));
    }
}
