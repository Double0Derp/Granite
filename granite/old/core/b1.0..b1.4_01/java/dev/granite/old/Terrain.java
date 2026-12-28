package dev.granite.old;

import net.minecraft.world.biome.source.BiomeSource;

/** Added to the overworld generator: the part of getChunk that only computes blocks and never touches the world. */
public interface Terrain {
    byte[] granite$terrain(int chunkX, int chunkZ);
    /** A generator on another thread needs its own biome source, because that keeps its results in fields. */
    void granite$setBiomes(BiomeSource source);
}
