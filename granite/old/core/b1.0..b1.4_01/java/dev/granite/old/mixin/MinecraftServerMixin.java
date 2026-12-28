package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ChunkAhead;
import dev.granite.old.ServerChunks;
import dev.granite.old.SpawnArea;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.chunk.ServerChunkCache;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    @Unique private int granite$startX, granite$startZ, granite$asked = -1;

    /** The start loads a square of chunks row by row: ask for the next ones of it ahead of time. */
    @WrapOperation(method = "loadWorld", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/chunk/ServerChunkCache;loadChunk(II)Lnet/minecraft/world/chunk/WorldChunk;"))
    private WorldChunk granite$ahead(ServerChunkCache cache, int x, int z, Operation<WorldChunk> original) {
        ChunkAhead ahead = ((ServerChunks) cache).granite$ahead();
        if (ahead != null) {
            int side = SpawnArea.SIDE;
            if (granite$asked < 0) { granite$startX = x; granite$startZ = z; granite$asked = 0; }
            int at = (x - granite$startX) * side + z - granite$startZ, last = side * side - 1;
            for (int to = Math.min(at + 24, last); granite$asked <= to; granite$asked++) {
                int cx = granite$startX + granite$asked / side, cz = granite$startZ + granite$asked % side;
                if (granite$asked >= at && !cache.hasChunk(cx, cz)) ahead.request(cx, cz);
            }
            if (at >= last) {
                WorldChunk chunk = original.call(cache, x, z);
                ahead.clear();
                return chunk;
            }
        }
        return original.call(cache, x, z);
    }
}
