package dev.granite.old.mixin;

import dev.granite.old.ChunksAhead;
import net.minecraft.server.ChunkMap;
import net.minecraft.server.entity.living.player.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chunks a player is about to see are prepared at once, and after them the next row in the direction the player moves. */
@Mixin(ChunkMap.class)
abstract class ViewMixin {
    @Shadow private int chunkViewDistance;
    @Shadow public abstract ServerWorld getWorld();

    @Inject(method = "addPlayer", at = @At("HEAD"))
    private void granite$join(ServerPlayerEntity player, CallbackInfo ci) {
        ChunksAhead ahead = ((ChunksAhead.Owner) getWorld().getChunkSource()).granite$ahead(); if (ahead == null) return;
        int px = (int) player.x >> 4, pz = (int) player.z >> 4, r = chunkViewDistance;
        for (int x = px - r; x <= px + r; x++) for (int z = pz - r; z <= pz + r; z++) ahead.want(x, z, false);
    }

    @Inject(method = "movePlayer", at = @At("HEAD"))
    private void granite$move(ServerPlayerEntity player, CallbackInfo ci) {
        double mx = player.trackedX - player.x, mz = player.trackedZ - player.z;
        if (mx * mx + mz * mz < 64.0) return;  // the same limit as the original
        int px = (int) player.x >> 4, pz = (int) player.z >> 4, ox = (int) player.trackedX >> 4, oz = (int) player.trackedZ >> 4;
        if (px == ox && pz == oz) return;
        ChunksAhead ahead = ((ChunksAhead.Owner) getWorld().getChunkSource()).granite$ahead(); if (ahead == null) return;
        int r = chunkViewDistance;
        for (int pass = 0; pass < 2; pass++) {
            for (int x = px - r; x <= px + r; x++) for (int z = pz - r; z <= pz + r; z++)
                if (Math.abs(x - ox) > r || Math.abs(z - oz) > r) ahead.want(x, z, pass == 1);
            int dx = Integer.signum(px - ox), dz = Integer.signum(pz - oz); ox = px; oz = pz; px += dx; pz += dz;
        }
    }
}
