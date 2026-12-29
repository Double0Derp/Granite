package com.ishland.c2me.mixin.optimization.reduce_allocs;

import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicReferenceArray;

@Mixin(Util.class)
public class MixinUtil {

    /**
     * @author ishland
     * @reason use another impl
     */
    @Overwrite
    public static <V> CompletableFuture<List<V>> combine(List<CompletableFuture<V>> futures) {
        // Granite: one counter in place of a chain with a link for every future (289 of them for one structure step)
        final int size = futures.size();
        if (size == 0) return CompletableFuture.completedFuture(new ArrayList<>());
        final CompletableFuture<List<V>> all = new CompletableFuture<>();
        final AtomicReferenceArray<V> values = new AtomicReferenceArray<>(size);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final AtomicInteger left = new AtomicInteger(size);
        for (int i = 0; i < size; i++) {
            final int index = i;
            futures.get(i).whenComplete((value, error) -> {
                if (error == null) values.set(index, value);
                else failure.compareAndSet(null, error);
                if (left.decrementAndGet() != 0) return;
                if (failure.get() != null) {
                    all.completeExceptionally(failure.get());
                    return;
                }
                final List<V> list = new ArrayList<>(size);
                for (int j = 0; j < size; j++) list.add(values.get(j));
                all.complete(list);
            });
        }
        return all;
    }
}
