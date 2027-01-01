package dev.granite.core.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stopping the server and "/save-all flush" repeat flush() until every chunk's entities are loaded and saved. flush()
 * runs the queue in which vanilla finishes loading them, but C2ME finishes it in the chunk system's main thread queue,
 * which nobody runs then: with a chunk still loading, the server never stops. Run that queue here as well.
 */
@Mixin(EntityStorage.class)
abstract class EntityStorageMixin {
    @Shadow @Final private ServerLevel level;

    @Inject(method = "flush", at = @At("RETURN"))
    private void granite$finishLoading(boolean sync, CallbackInfo ci) {
        if (!this.level.getServer().isSameThread()) return;
        while (this.level.getChunkSource().pollTask()) { }
    }
}
