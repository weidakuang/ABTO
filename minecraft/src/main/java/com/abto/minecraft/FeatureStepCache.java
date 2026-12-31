package com.abto.minecraft;

import net.minecraftforge.common.util.ClearableLazy;

/** Serialize lazy publication and invalidation; decoration itself remains parallel. */
public final class FeatureStepCache<T> implements ClearableLazy<T> {
    private final ClearableLazy<T> delegate;
    public FeatureStepCache(ClearableLazy<T> delegate){this.delegate=java.util.Objects.requireNonNull(delegate);}
    @Override public synchronized T get(){return delegate.get();}
    @Override public synchronized void invalidate(){delegate.invalidate();}
}
