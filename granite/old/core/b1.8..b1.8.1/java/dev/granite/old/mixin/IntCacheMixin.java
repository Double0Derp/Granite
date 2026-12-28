package dev.granite.old.mixin;

import dev.granite.old.ahead.Ahead;
import dev.granite.old.ahead.WorkerInts;
import net.minecraft.world.biome.IntCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(IntCache.class)
public abstract class IntCacheMixin {
    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private static void granite$get(int size, CallbackInfoReturnable<int[]> cir) {
        if (Thread.currentThread() instanceof Ahead.Worker) cir.setReturnValue(WorkerInts.get(size));
    }

    @Inject(method = "next", at = @At("HEAD"), cancellable = true)
    private static void granite$next(CallbackInfo ci) {
        if (Thread.currentThread() instanceof Ahead.Worker) { WorkerInts.next(); ci.cancel(); }
    }
}
