package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.core.ForceLoadBatch;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerLevel.class)
abstract class ServerLevelForceMixin {
    @WrapOperation(method = "setChunkForced",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"))
    private LevelChunk granite$deferLoad(ServerLevel level, int x, int z, Operation<LevelChunk> original) {
        List<ForceLoadBatch.Pending> batch = ForceLoadBatch.current();
        if (batch == null) return original.call(level, x, z);
        batch.add(new ForceLoadBatch.Pending(level, x, z));
        return null; // vanilla discards this value
    }
}
