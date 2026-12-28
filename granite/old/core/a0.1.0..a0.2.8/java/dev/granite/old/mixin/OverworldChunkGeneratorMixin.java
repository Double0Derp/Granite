package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.Ahead;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(OverworldChunkGenerator.class)
abstract class OverworldChunkGeneratorMixin implements Ahead.Worker {
    @Unique private boolean granite$worker;

    @Override public void granite$worker() { granite$worker = true; }
    @Override public boolean granite$isWorker() { return granite$worker; }

    /** On a worker the height map step is left out: it reads and lights neighbouring chunks. */
    @WrapOperation(method = "getChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/WorldChunk;populateHeightMap()V"))
    private void granite$later(WorldChunk chunk, Operation<Void> original) {
        if (!granite$worker) original.call(chunk);
    }
}
