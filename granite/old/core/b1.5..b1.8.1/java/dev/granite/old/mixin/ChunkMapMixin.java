package dev.granite.old.mixin;

import dev.granite.old.ahead.Ahead;
import net.minecraft.server.ChunkMap;
import net.minecraft.server.entity.mob.player.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    @Shadow public abstract int getViewDistance(); // in blocks, one chunk short

    @Inject(method = "addPlayer", at = @At("HEAD"))
    private void granite$join(ServerPlayerEntity player, CallbackInfo ci) { Ahead.around(player, this.getViewDistance() / 16 + 1); }

    @Inject(method = "movePlayer", at = @At("HEAD"))
    private void granite$move(ServerPlayerEntity player, CallbackInfo ci) { Ahead.moved(player, player.trackedX, player.trackedZ, this.getViewDistance() / 16 + 1); }
}
