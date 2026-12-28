package dev.granite.old.ahead;

import java.util.Random;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;

/** On the terrain generators, so that copies of one can work on other threads. */
public interface Terrain {
    /** A generator for the same world that shares nothing it writes to. Called on any thread. */
    ChunkSource granite$copy();
    Random granite$random();
    /** On a copy, after a chunk: what else the game's own generator should get. */
    Object granite$extra(int chunkX, int chunkZ);
    /** On the game's generator: may chunks from copies be used yet? */
    boolean granite$ready();
    /** On the game's generator, main thread: do for a copy's chunk what a copy can't. */
    void granite$finish(WorldChunk chunk, Object extra);
}
