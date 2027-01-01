package dev.granite.old.mixin;

import dev.granite.old.ChunksAhead;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.chunk.ServerChunkCache;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.ChunkGenerator;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.storage.ChunkStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerChunkCache.class)
abstract class ChunkCacheMixin implements ChunksAhead.Owner {
    @Shadow @Final private ServerWorld world;
    @Shadow @Final private ChunkStorage storage;
    @Shadow @Final private ChunkGenerator generator;
    @Shadow @Final private Long2ObjectMap<WorldChunk> chunks;
    @Unique private ChunksAhead granite$ahead;
    @Unique private boolean granite$made;

    // Made on first use: the world is not finished when its chunk cache is constructed.
    @Override public ChunksAhead granite$ahead() {
        if (!granite$made) { granite$made = true; granite$ahead = ChunksAhead.create(world, this, storage, generator); }
        return granite$ahead;
    }
    @Override public boolean granite$loaded(int x, int z) { return chunks.containsKey(ChunkPos.toLong(x, z)); }

    @Inject(method = "loadChunkFromStorage", at = @At("HEAD"))
    private void granite$begin(int x, int z, CallbackInfoReturnable<WorldChunk> cir) {
        if (granite$ahead != null) granite$ahead.begin(x, z);
    }
    @Inject(method = "saveChunk", at = @At("HEAD"))
    private void granite$saved(WorldChunk chunk, CallbackInfo ci) {
        if (granite$ahead != null) granite$ahead.drop(chunk.chunkX, chunk.chunkZ);
    }
}
