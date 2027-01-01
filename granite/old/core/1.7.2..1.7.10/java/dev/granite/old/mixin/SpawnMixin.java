package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ChunksAhead;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MinecraftServer.class)
abstract class SpawnMixin {
    @WrapOperation(method = "prepareWorlds", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ServerWorld;getSpawnPoint()Lnet/minecraft/util/math/Vec3i;"))
    private Vec3i granite$spawnArea(ServerWorld world, Operation<Vec3i> original) {
        Vec3i p = original.call(world); ChunksAhead ahead = ((ChunksAhead.Owner) world.chunkCache).granite$ahead();
        if (ahead != null) ahead.spawn(p.x, p.z);
        return p;
    }
}
