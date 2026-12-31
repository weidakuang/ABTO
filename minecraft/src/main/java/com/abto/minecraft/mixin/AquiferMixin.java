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

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.*;
import org.apache.commons.lang3.mutable.MutableDouble;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** C2ME 276cf8d aquifer preloading/method splitting, adapted to vanilla 26.2. */
@Mixin(Aquifer.NoiseBasedAquifer.class)
public abstract class AquiferMixin implements com.abto.minecraft.AirCells.Fluid {
    @Override public int abto$sampleCeiling(){return skipSamplingAboveY;}
    @Override public void abto$clearSchedule(){shouldScheduleFluidUpdate=false;}
    @Shadow @Final private PositionalRandomFactory positionalRandomFactory;
    @Shadow @Final protected long[] aquiferLocationCache;
    @Shadow @Final protected int minGridX;
    @Shadow @Final protected int minGridY;
    @Shadow @Final protected int minGridZ;
    @Shadow @Final protected int gridSizeX;
    @Shadow @Final protected int gridSizeZ;
    @Shadow @Final private Aquifer.FluidPicker globalFluidPicker;
    @Shadow @Final private int skipSamplingAboveY;
    @Shadow @Final private static double FLOWING_UPDATE_SIMULARITY;
    @Shadow protected boolean shouldScheduleFluidUpdate;
    @Shadow protected abstract int getIndex(int x, int y, int z);
    @Shadow protected static double similarity(int a, int b) { throw new AssertionError(); }
    @Shadow private Aquifer.FluidStatus getAquiferStatus(int index) { throw new AssertionError(); }
    @Shadow private double calculatePressure(DensityFunction.FunctionContext context, MutableDouble noise,
            Aquifer.FluidStatus first, Aquifer.FluidStatus second) { throw new AssertionError(); }
    @Shadow protected static int gridX(int x) { throw new AssertionError(); }
    @Shadow protected static int gridY(int y) { throw new AssertionError(); }
    @Shadow protected static int gridZ(int z) { throw new AssertionError(); }
    @Shadow private static int fromGridX(int x, int offset) { throw new AssertionError(); }
    @Shadow private static int fromGridY(int y, int offset) { throw new AssertionError(); }
    @Shadow private static int fromGridZ(int z, int offset) { throw new AssertionError(); }
    @Unique private int[] abto$centers;
    @Unique private int abto$distance1;
    @Unique private int abto$distance2;
    @Unique private int abto$distance3;
    @Unique private int abto$distance4;
    @Unique private int abto$index1;
    @Unique private int abto$index2;
    @Unique private int abto$index3;
    @Unique private int abto$index4;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void abto$prepareCenters(CallbackInfo ci) {
        // Custom factories may have side effects or depend on sampling order.
        Class<?> factory = positionalRandomFactory.getClass();
        if (factory != LegacyRandomSource.LegacyPositionalRandomFactory.class
                && factory != XoroshiroRandomSource.XoroshiroPositionalRandomFactory.class) return;
        abto$centers = new int[aquiferLocationCache.length * 3];
        int sizeY = aquiferLocationCache.length / (gridSizeX * gridSizeZ);
        for (int y = 0; y < sizeY; y++) for (int z = 0; z < gridSizeZ; z++) for (int x = 0; x < gridSizeX; x++) {
            int gx = minGridX + x, gy = minGridY + y, gz = minGridZ + z;
            RandomSource random = positionalRandomFactory.at(gx, gy, gz);
            long location = BlockPos.asLong(fromGridX(gx, random.nextInt(10)),
                    fromGridY(gy, random.nextInt(9)), fromGridZ(gz, random.nextInt(10)));
            int index = getIndex(gx, gy, gz);
            aquiferLocationCache[index] = location;
            // Decode after packing: retain vanilla's coordinate wrapping for tall/custom worlds.
            abto$centers[index * 3] = BlockPos.getX(location);
            abto$centers[index * 3 + 1] = BlockPos.getY(location);
            abto$centers[index * 3 + 2] = BlockPos.getZ(location);
        }
    }

    /** @author ishland, ABTO contributors
     * @reason Split nearest-center search from fluid evaluation; preserve 26.2 pressure arithmetic. */
    @Overwrite
    public BlockState computeSubstance(final DensityFunction.FunctionContext context, final double density) {
        if (density > 0.0) {
            this.shouldScheduleFluidUpdate = false;
            return null;
        }

        int posX = context.blockX();
        int posY = context.blockY();
        int posZ = context.blockZ();
        Aquifer.FluidStatus globalFluid = this.globalFluidPicker.computeFluid(posX, posY, posZ);
        if (posY > this.skipSamplingAboveY) {
            this.shouldScheduleFluidUpdate = false;
            return globalFluid.at(posY);
        }

        if (globalFluid.at(posY).is(Blocks.LAVA)) {
            this.shouldScheduleFluidUpdate = false;
            return SharedConstants.DEBUG_DISABLE_FLUID_GENERATION ? Blocks.AIR.defaultBlockState() : Blocks.LAVA.defaultBlockState();
        }

        if(abto$centers!=null && abto$centers.length<=12288 && posY>=-1984 && posY<=1984
                && posX>=-30000000 && posX<=30000000 && posZ>=-30000000 && posZ<=30000000)
            abto$fastNearest(posX,posY,posZ);
        else abto$nearest(posX, posY, posZ);
        int distanceSqr1 = abto$distance1;
        int distanceSqr2 = abto$distance2;
        int distanceSqr3 = abto$distance3;
        int distanceSqr4 = abto$distance4;
        int closestIndex1 = abto$index1;
        int closestIndex2 = abto$index2;
        int closestIndex3 = abto$index3;
        int closestIndex4 = abto$index4;

        Aquifer.FluidStatus closestStatus1 = this.getAquiferStatus(closestIndex1);
        double similarity12 = similarity(distanceSqr1, distanceSqr2);
        BlockState fluidState = closestStatus1.at(posY);
        BlockState actualFluidState = SharedConstants.DEBUG_DISABLE_FLUID_GENERATION ? Blocks.AIR.defaultBlockState() : fluidState;
        if (similarity12 <= 0.0) {
            if (similarity12 >= FLOWING_UPDATE_SIMULARITY) {
                Aquifer.FluidStatus closestStatus2 = this.getAquiferStatus(closestIndex2);
                this.shouldScheduleFluidUpdate = !closestStatus1.equals(closestStatus2);
            } else {
                this.shouldScheduleFluidUpdate = false;
            }

            return actualFluidState;
        } else {
            if (fluidState.is(Blocks.WATER) && this.globalFluidPicker.computeFluid(posX, posY - 1, posZ).at(posY - 1).is(Blocks.LAVA)) {
                this.shouldScheduleFluidUpdate = true;
                return actualFluidState;
            }

            MutableDouble barrierNoiseValue = new MutableDouble(Double.NaN);
            Aquifer.FluidStatus closestStatus2 = this.getAquiferStatus(closestIndex2);
            double barrier12 = similarity12 * this.calculatePressure(context, barrierNoiseValue, closestStatus1, closestStatus2);
            if (density + barrier12 > 0.0) {
                this.shouldScheduleFluidUpdate = false;
                return null;
            }

            Aquifer.FluidStatus closestStatus3 = this.getAquiferStatus(closestIndex3);
            double similarity13 = similarity(distanceSqr1, distanceSqr3);
            if (similarity13 > 0.0) {
                double barrier13 = similarity12 * similarity13 * this.calculatePressure(context, barrierNoiseValue, closestStatus1, closestStatus3);
                if (density + barrier13 > 0.0) {
                    this.shouldScheduleFluidUpdate = false;
                    return null;
                }
            }

            double similarity23 = similarity(distanceSqr2, distanceSqr3);
            if (similarity23 > 0.0) {
                double barrier23 = similarity12 * similarity23 * this.calculatePressure(context, barrierNoiseValue, closestStatus2, closestStatus3);
                if (density + barrier23 > 0.0) {
                    this.shouldScheduleFluidUpdate = false;
                    return null;
                }
            }

            boolean mayFlow12 = !closestStatus1.equals(closestStatus2);
            boolean mayFlow23 = similarity23 >= FLOWING_UPDATE_SIMULARITY && !closestStatus2.equals(closestStatus3);
            boolean mayFlow13 = similarity13 >= FLOWING_UPDATE_SIMULARITY && !closestStatus1.equals(closestStatus3);
            if (!mayFlow12 && !mayFlow23 && !mayFlow13) {
                this.shouldScheduleFluidUpdate = similarity13 >= FLOWING_UPDATE_SIMULARITY
                    && similarity(distanceSqr1, distanceSqr4) >= FLOWING_UPDATE_SIMULARITY
                    && !closestStatus1.equals(this.getAquiferStatus(closestIndex4));
            } else {
                this.shouldScheduleFluidUpdate = true;
            }

            return actualFluidState;
        }
    }

    @Unique
    private void abto$fastNearest(int x,int y,int z) {
        int start=getIndex(gridX(x-5),gridY(y+1)-1,gridZ(z-5));
        int pitch=gridSizeX, plane=pitch*gridSizeZ;
        int a=Integer.MAX_VALUE,b=a,c=a,d=a;
        int[] points=abto$centers;
        int rank=11;
        for(int side=0;side<2;side++){
            int base=start+side;
            for(int row=0;row<3;row++,base+=plane){
                for(int column=0;column<2;column++){
                    int index=base+column*pitch;
                    int p=3*index;
                    int dx=points[p]-x,dy=points[p+1]-y,dz=points[p+2]-z;
                    int v=((dx*dx+dy*dy+dz*dz)<<16)|(rank--<<12)|index;
                    int t=Math.max(v,a);a=Math.min(v,a);
                    int u=Math.max(t,b);b=Math.min(t,b);
                    int w=Math.max(u,c);c=Math.min(u,c);
                    d=Math.min(w,d);
                }
            }
        }
        abto$distance1=a>>>16; abto$index1=a&4095;
        abto$distance2=b>>>16; abto$index2=b&4095;
        abto$distance3=c>>>16; abto$index3=c&4095;
        abto$distance4=d>>>16; abto$index4=d&4095;
    }

    @Unique
    private void abto$nearest(int posX, int posY, int posZ) {
        int xAnchor = gridX(posX + -5);
        int yAnchor = gridY(posY + 1);
        int zAnchor = gridZ(posZ + -5);
        int distanceSqr1 = Integer.MAX_VALUE;
        int distanceSqr2 = Integer.MAX_VALUE;
        int distanceSqr3 = Integer.MAX_VALUE;
        int distanceSqr4 = Integer.MAX_VALUE;
        int closestIndex1 = 0;
        int closestIndex2 = 0;
        int closestIndex3 = 0;
        int closestIndex4 = 0;

        for (int x1 = 0; x1 <= 1; x1++) {
            for (int y1 = -1; y1 <= 1; y1++) {
                for (int z1 = 0; z1 <= 1; z1++) {
                    int spacedGridX = xAnchor + x1;
                    int spacedGridY = yAnchor + y1;
                    int spacedGridZ = zAnchor + z1;
                    int index = this.getIndex(spacedGridX, spacedGridY, spacedGridZ);
                    long location = 0L;
                    if (abto$centers == null) {
                        long existingLocation = this.aquiferLocationCache[index];
                        if (existingLocation != Long.MAX_VALUE) {
                            location = existingLocation;
                        } else {
                            RandomSource random = this.positionalRandomFactory.at(spacedGridX, spacedGridY, spacedGridZ);
                            location = BlockPos.asLong(
                                fromGridX(spacedGridX, random.nextInt(10)),
                                fromGridY(spacedGridY, random.nextInt(9)),
                                fromGridZ(spacedGridZ, random.nextInt(10))
                            );
                            this.aquiferLocationCache[index] = location;
                        }

                    }

                    int offset = index * 3;
                    int dx = (abto$centers == null ? BlockPos.getX(location) : abto$centers[offset]) - posX;
                    int dy = (abto$centers == null ? BlockPos.getY(location) : abto$centers[offset + 1]) - posY;
                    int dz = (abto$centers == null ? BlockPos.getZ(location) : abto$centers[offset + 2]) - posZ;
                    int newDistance = dx * dx + dy * dy + dz * dz;
                    if (distanceSqr1 >= newDistance) {
                        closestIndex4 = closestIndex3;
                        closestIndex3 = closestIndex2;
                        closestIndex2 = closestIndex1;
                        closestIndex1 = index;
                        distanceSqr4 = distanceSqr3;
                        distanceSqr3 = distanceSqr2;
                        distanceSqr2 = distanceSqr1;
                        distanceSqr1 = newDistance;
                    } else if (distanceSqr2 >= newDistance) {
                        closestIndex4 = closestIndex3;
                        closestIndex3 = closestIndex2;
                        closestIndex2 = index;
                        distanceSqr4 = distanceSqr3;
                        distanceSqr3 = distanceSqr2;
                        distanceSqr2 = newDistance;
                    } else if (distanceSqr3 >= newDistance) {
                        closestIndex4 = closestIndex3;
                        closestIndex3 = index;
                        distanceSqr4 = distanceSqr3;
                        distanceSqr3 = newDistance;
                    } else if (distanceSqr4 >= newDistance) {
                        closestIndex4 = index;
                        distanceSqr4 = newDistance;
                    }
                }
            }
        }

        abto$distance1 = distanceSqr1;
        abto$distance2 = distanceSqr2;
        abto$distance3 = distanceSqr3;
        abto$distance4 = distanceSqr4;
        abto$index1 = closestIndex1;
        abto$index2 = closestIndex2;
        abto$index3 = closestIndex3;
        abto$index4 = closestIndex4;
    }
}
