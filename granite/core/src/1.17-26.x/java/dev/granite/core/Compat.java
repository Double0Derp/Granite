package dev.granite.core;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.RandomState;

/** The few vanilla APIs that differ between the Minecraft versions Granite builds for (this copy: 26.x). */
public final class Compat {
    private Compat() { }

    interface Biomes { Holder<Biome> at(int qx, int qy, int qz); }

    static int x(ChunkPos p) { return p.x(); }
    static int z(ChunkPos p) { return p.z(); }

    static String gameId() { return SharedConstants.getCurrentVersion().id(); }
    public static int dataVersion() { return SharedConstants.WORLD_VERSION; }

    public static String name(Holder<?> h) { return h.getRegisteredName(); }

    /** Biome lookups that skip the source's cache, so sampling for the cache key leaves no trace. */
    static Biomes biomes(BiomeSource source, RandomState randomState) {
        var resolver = source.createUncachedResolver(randomState);
        return resolver::getNoiseBiome;
    }

    /** The fluid at this place gets its first update when the chunk is ready. */
    public static void scheduleFluid(net.minecraft.world.level.chunk.ChunkAccess chunk, net.minecraft.core.BlockPos pos) { chunk.markPosForPostprocessing(pos); }
}
