package com.abto.minecraft.density;

/** Monomorphic native-state entries for the experimental array loop. */
public interface InterpolatorUpdateAccess {
    void abto$updateForY(double factor);
    void abto$updateForX(double factor);
    void abto$updateForZ(double factor);
    void abto$swapSlices();
}
