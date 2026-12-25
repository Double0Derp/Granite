package dev.granite.core.mixin;

import dev.granite.core.GraniteConfig;
import net.minecraft.server.network.PlayerChunkSender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Starts each player at a higher chunk send rate; the client still takes over the rate after its first batches. */
@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin {
    @ModifyConstant(method = "<init>", constant = @Constant(floatValue = 9.0f))
    private float granite$initialRate(float vanilla) {
        return Math.max(vanilla, GraniteConfig.INITIAL_CHUNKS_PER_TICK);
    }
}
