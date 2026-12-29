package dev.granite.old.mixin;

import dev.granite.old.ChunksAhead;
import java.util.ArrayList;
import net.minecraft.world.biome.IntCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The biome layers borrow their arrays from one shared pool; with chunks prepared on other threads, each thread needs its own. */
@Mixin(IntCache.class)
abstract class IntCacheMixin {
    // {free small, used small, free large, used large}
    @Unique private static final ThreadLocal<ArrayList<int[]>[]> granite$POOL = new ThreadLocal<ArrayList<int[]>[]>() {
        @SuppressWarnings("unchecked") @Override protected ArrayList<int[]>[] initialValue() {
            return new ArrayList[]{new ArrayList<int[]>(), new ArrayList<int[]>(), new ArrayList<int[]>(), new ArrayList<int[]>()};
        }
    };

    @Inject(method = "push", at = @At("HEAD"), cancellable = true)
    private static void granite$get(int size, CallbackInfoReturnable<int[]> cir) {
        if (!ChunksAhead.ON) return;
        ArrayList<int[]>[] p = granite$POOL.get(); int o = size <= 256 ? 0 : 2; int[] a = null;
        while (a == null && !p[o].isEmpty()) { a = p[o].remove(p[o].size() - 1); if (a.length < size) a = null; }  // too small: leave it to the garbage collector
        if (a == null) a = new int[Math.max(256, size)];
        p[o + 1].add(a); cir.setReturnValue(a);
    }
    @Inject(method = "pop", at = @At("HEAD"), cancellable = true)
    private static void granite$next(CallbackInfo ci) {
        if (!ChunksAhead.ON) return;
        ArrayList<int[]>[] p = granite$POOL.get();
        for (int o = 0; o < 4; o += 2) { p[o].addAll(p[o + 1]); p[o + 1].clear(); }
        ci.cancel();
    }
}
