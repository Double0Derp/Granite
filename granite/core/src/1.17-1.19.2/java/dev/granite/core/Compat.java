package dev.granite.core;

import net.minecraft.SharedConstants;

/** The few vanilla APIs that differ between the Minecraft versions Granite builds for (this copy: 1.17 to 1.19.2). */
public final class Compat {
    private Compat() { }

    public static int dataVersion() { return SharedConstants.getCurrentVersion().getWorldVersion(); }

    /** The fluid at this place gets its first update when the chunk is ready. */
    public static void scheduleFluid(net.minecraft.world.level.chunk.ChunkAccess chunk, net.minecraft.core.BlockPos pos) { chunk.markPosForPostprocessing(pos); }
}
