package dev.granite.core;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.RandomState;

/** The few vanilla APIs that differ between the Minecraft versions Granite builds for (this copy: 1.20 to 1.21.5). */
public final class Compat {
    private Compat() { }

    interface Biomes { Holder<Biome> at(int qx, int qy, int qz); }

    static int x(ChunkPos p) { return p.x; }
    static int z(ChunkPos p) { return p.z; }

    static String gameId() { return SharedConstants.getCurrentVersion().getId(); }
    public static int dataVersion() { return SharedConstants.getCurrentVersion().getDataVersion().getVersion(); }

    public static String name(Holder<?> h) { return h.unwrapKey().map(k -> k.location().toString()).orElse("[unregistered]"); }

    /** Samples biomes the same way world generation does. */
    static Biomes biomes(BiomeSource source, RandomState randomState) {
        Climate.Sampler sampler = randomState.sampler();
        return (qx, qy, qz) -> source.getNoiseBiome(qx, qy, qz, sampler);
    }

    /** The fluid at this place gets its first update when the chunk is ready. */
    public static void scheduleFluid(net.minecraft.world.level.chunk.ChunkAccess chunk, net.minecraft.core.BlockPos pos) { chunk.markPosForPostprocessing(pos); }
}
