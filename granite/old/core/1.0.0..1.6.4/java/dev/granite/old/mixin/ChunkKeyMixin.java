package dev.granite.old.mixin;

import dev.granite.old.Options;
import net.minecraft.util.Long2ObjectHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The original hash of a chunk position is x ^ z, so a square of chunks shares a few buckets with long lists. Nothing iterates this map. */
@Mixin(Long2ObjectHashMap.class)
abstract class ChunkKeyMixin {
    @Unique private static final boolean granite$ON = Options.on("chunk-lookup");
    @Inject(method = "hash(J)I", at = @At("HEAD"), cancellable = true)
    private static void granite$hash(long key, CallbackInfoReturnable<Integer> cir) {
        if (granite$ON) cir.setReturnValue((int) ((key * 0x9E3779B97F4A7C15L) >>> 32));
    }
}
