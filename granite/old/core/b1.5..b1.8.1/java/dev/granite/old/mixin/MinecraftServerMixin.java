package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ahead.Ahead;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.chunk.ServerChunkCache;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @Unique private static final int AHEAD = 16;

    /** The spawn area is loaded row by row, so the next chunks are known. */
    @WrapOperation(method = "loadWorld", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/chunk/ServerChunkCache;loadChunk(II)Lnet/minecraft/world/chunk/WorldChunk;"))
    private WorldChunk granite$spawn(ServerChunkCache cache, int x, int z, Operation<WorldChunk> original) {
        Vec3i spawn = ((World) ((ServerChunkCacheAccess) cache).granite$world()).getSpawnPoint();
        int minX = spawn.x - 196 >> 4, minZ = spawn.z - 196 >> 4, i = (x - minX) * 25 + z - minZ; // 25 by 25 chunks
        for (int n = i == 0 ? 1 : AHEAD; n <= AHEAD && i + n < 625; n++) Ahead.hint(cache, minX + (i + n) / 25, minZ + (i + n) % 25);
        return original.call(cache, x, z);
    }
}
