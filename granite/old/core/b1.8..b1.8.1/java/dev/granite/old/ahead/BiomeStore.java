package dev.granite.old.ahead;

/** On BiomeCache: its entry for a chunk, and a way to take over one that another cache of the same world worked out. */
public interface BiomeStore {
    Object granite$entry(int chunkX, int chunkZ);
    void granite$adopt(int chunkX, int chunkZ, Object entry);
}
