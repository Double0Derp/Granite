package dev.granite.old;

import net.minecraft.util.math.ChunkPos;

public final class ChunkKey {
    /** The game's own key: it repeats every 32768 chunks, and that has to stay so. */
    public static long of(int x, int z) { return ChunkPos.toInt(x, z); }
    /** for a key of the game's own chunk map */
    public static long of(Object key) { return (Integer) key; }
    public static Object object(int x, int z) { return ChunkPos.toInt(x, z); }
    private ChunkKey() { }
}
