package dev.granite.old.mixin;

import dev.granite.old.Options;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Beta 1.6.4 lets 50 rounds pass after every chunk packet. While much is changing in a new world, small updates take all the
 * turns and a player who joins gets no terrain. Beta 1.6.5 set the wait to 0; so does this.
 */
@Mixin(Connection.class)
abstract class ChunkPacketDelayMixin {
    @Unique private static final boolean ON = Options.on("fix-chunk-packet-delay");

    @ModifyConstant(method = "write", constant = @Constant(intValue = 50))
    private int granite$delay(int rounds) {
        return ON ? 0 : rounds;
    }
}
