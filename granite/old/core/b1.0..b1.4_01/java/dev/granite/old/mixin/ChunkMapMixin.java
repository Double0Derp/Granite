package dev.granite.old.mixin;

import dev.granite.old.ChunkAhead;
import dev.granite.old.ServerChunks;
import dev.granite.old.ViewOrder;
import net.minecraft.server.ChunkMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.entity.mob.player.ServerPlayerEntity;
import net.minecraft.server.world.chunk.ServerChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player who joins or moves makes the server load many chunks in one go: ask for all of them first. */
@Mixin(ChunkMap.class)
abstract class ChunkMapMixin {
    @Unique private static final int granite$VIEW = 10;
    @Shadow private MinecraftServer server;

    @Shadow private boolean isChunkWithinView(int chunkX, int chunkZ, int playerChunkX, int playerChunkZ) { throw new AssertionError(); }

    @Unique private void granite$ask(ServerChunkCache cache, ChunkAhead ahead, int x, int z) {
        if (!cache.hasChunk(x, z)) ahead.request(x, z);
    }

    @Inject(method = "addPlayer", at = @At("HEAD"))
    private void granite$join(ServerPlayerEntity player, CallbackInfo ci) {
        ServerChunkCache cache = server.world.chunkCache;
        ChunkAhead ahead = ((ServerChunks) cache).granite$ahead();
        if (ahead == null) return;
        int x = (int) player.x >> 4, z = (int) player.z >> 4;
        int[] order = ViewOrder.around(granite$VIEW);
        for (int i = 0; i < order.length; i += 2) granite$ask(cache, ahead, x + order[i], z + order[i + 1]);
    }

    @Inject(method = "movePlayer", at = @At("HEAD"))
    private void granite$move(ServerPlayerEntity player, CallbackInfo ci) {
        double dx = player.trackedX - player.x, dz = player.trackedZ - player.z;
        if (dx * dx + dz * dz < 64.0) return; // the game looks at chunks only after 8 blocks
        ServerChunkCache cache = server.world.chunkCache;
        ChunkAhead ahead = ((ServerChunks) cache).granite$ahead();
        if (ahead == null) return;
        int x = (int) player.x >> 4, z = (int) player.z >> 4, oldX = (int) player.trackedX >> 4, oldZ = (int) player.trackedZ >> 4;
        if (x == oldX && z == oldZ) return;
        for (int cx = x - granite$VIEW; cx <= x + granite$VIEW; cx++) for (int cz = z - granite$VIEW; cz <= z + granite$VIEW; cz++) {
            if (!isChunkWithinView(cx, cz, oldX, oldZ)) granite$ask(cache, ahead, cx, cz);
        }
    }

    @Inject(method = {"addPlayer", "movePlayer"}, at = @At("RETURN"))
    private void granite$done(ServerPlayerEntity player, CallbackInfo ci) {
        ChunkAhead ahead = ((ServerChunks) server.world.chunkCache).granite$ahead();
        if (ahead != null) ahead.clear();
    }
}
