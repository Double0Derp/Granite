package dev.granite.old.mixin;

import dev.granite.old.ahead.Ahead;
import dev.granite.old.ahead.Unlit;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldChunk.class)
public abstract class WorldChunkMixin implements Unlit {
    @Shadow private void lightGaps(int localX, int localZ) { }
    @Unique private boolean granite$unlit;

    @Inject(method = "lightGaps", at = @At("HEAD"), cancellable = true)
    private void granite$later(int localX, int localZ, CallbackInfo ci) {
        if (Thread.currentThread() instanceof Ahead.Worker) { this.granite$unlit = true; ci.cancel(); }
    }

    /** Columns inside do nothing for a chunk that isn't in the world yet: all their neighbours are in the same chunk. */
    @Override public void granite$lightBorder() {
        if (!this.granite$unlit) return;
        this.granite$unlit = false;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++)
            if (x == 0 || x == 15 || z == 0 || z == 15) this.lightGaps(x, z);
    }
}
