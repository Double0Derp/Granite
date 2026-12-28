package dev.granite.old.mixin;

import dev.granite.old.Ahead;
import net.minecraft.server.ChunkMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.entity.mob.player.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Prepares the chunks a player is about to get, and those one step further the same way. */
@Mixin(ChunkMap.class)
abstract class ChunkMapMixin {
    @Shadow private MinecraftServer server;

    @Inject(method = "addPlayer", at = @At("HEAD"))
    private void granite$join(ServerPlayerEntity player, CallbackInfo ci) {
        ((Ahead.Cache) server.world.chunkCache).granite$prepare((int) player.x >> 4, (int) player.z >> 4, 10);
    }

    @Inject(method = "movePlayer", at = @At("HEAD"))
    private void granite$move(ServerPlayerEntity player, CallbackInfo ci) {
        double mx = player.trackedX - player.x, mz = player.trackedZ - player.z;
        if (mx * mx + mz * mz < 64) return; // the game waits for 8 blocks as well
        int x = (int) player.x >> 4, z = (int) player.z >> 4, dx = x - ((int) player.trackedX >> 4), dz = z - ((int) player.trackedZ >> 4);
        if (dx == 0 && dz == 0) return;
        Ahead.Cache cache = (Ahead.Cache) server.world.chunkCache;
        cache.granite$prepare(x, z, 10);
        cache.granite$prepare(x + Integer.signum(dx), z + Integer.signum(dz), 10);
    }
}
