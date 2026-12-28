package dev.granite.old.mixin;

import dev.granite.old.Ahead;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    @Shadow public ServerWorld world;
    @Unique private boolean granite$asked;

    /** Runs before each row of the spawn area. The first one asks for the whole area. */
    @Inject(method = "loadWorld", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;logProgress(Ljava/lang/String;I)V"))
    private void granite$prepareSpawn(CallbackInfo ci) {
        if (granite$asked) return;
        granite$asked = true;
        ((Ahead.Cache) world.chunkCache).granite$prepare(world.spawnPointX >> 4, world.spawnPointZ >> 4, 10);
    }
}
