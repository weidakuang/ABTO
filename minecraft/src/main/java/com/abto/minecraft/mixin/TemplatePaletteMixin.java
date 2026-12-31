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

import java.util.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** C2ME 276cf8d palette-cache fix, also covering 26.2's lazy jigsaw list. */
@Mixin(StructureTemplate.Palette.class)
public abstract class TemplatePaletteMixin {
    @Shadow @Final @Mutable private Map<Block,List<StructureTemplate.StructureBlockInfo>> cache;
    @Shadow private List<StructureTemplate.JigsawBlockInfo> cachedJigsaws;
    @Shadow public abstract List<StructureTemplate.StructureBlockInfo> blocks(Block filter);

    @Inject(method="<init>",at=@At("RETURN"))
    private void abto$synchronizeCache(CallbackInfo ci){cache=Collections.synchronizedMap(cache);}

    /** @author ABTO contributors
     * @reason Publish the jigsaw cache through the same per-palette monitor as filtered blocks. */
    @Overwrite
    public List<StructureTemplate.JigsawBlockInfo> jigsaws(){
        synchronized(cache){
            if(cachedJigsaws==null)cachedJigsaws=blocks(Blocks.JIGSAW).stream().map(StructureTemplate.JigsawBlockInfo::of).toList();
            return cachedJigsaws;
        }
    }
}
