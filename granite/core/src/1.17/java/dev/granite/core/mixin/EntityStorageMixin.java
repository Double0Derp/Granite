package dev.granite.core.mixin;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft 1.17 hangs in "/save-all flush", and can when it stops, if a chunk's entities are still loading: saving waits
 * for them, and the server's task queue, where loading them ends, doesn't run meanwhile. 1.17.1 gave them a queue of their
 * own that runs while saving. This does the same.
 */
@Mixin(EntityStorage.class)
abstract class EntityStorageMixin {
    @Shadow @Final private ServerLevel level;
    @Unique private final ConcurrentLinkedQueue<Runnable> granite$loading = new ConcurrentLinkedQueue<>();

    @Unique private void granite$finishLoading() {
        for (Runnable r; (r = this.granite$loading.poll()) != null; ) r.run();
    }

    @ModifyArg(method = "loadEntities", at = @At(value = "INVOKE",
        target = "Ljava/util/concurrent/CompletableFuture;thenApplyAsync(Ljava/util/function/Function;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private Executor granite$ownQueue(Executor server) {
        return task -> {
            this.granite$loading.add(task);
            server.execute(this::granite$finishLoading);
        };
    }

    @Inject(method = "flush", at = @At("RETURN"))
    private void granite$whileSaving(CallbackInfo ci) {
        if (this.level.getServer().isSameThread()) this.granite$finishLoading();
    }
}
