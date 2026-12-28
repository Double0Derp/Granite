package dev.granite.old;

import net.minecraft.world.chunk.WorldChunk;

/**
 * Chunk position to loaded chunk. The game's own key hashes x << 16 ^ z, which puts whole rows with negative
 * coordinates into one bucket, and it makes a key object for every lookup. Used by the server thread only.
 */
public final class ChunkTable {
    private long[] keys = new long[2048];
    private WorldChunk[] values = new WorldChunk[2048];
    private int size;
    private long lastKey;
    private WorldChunk last;

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
    private static int slot(long k, int mask) { long h = k * 0x9E3779B97F4A7C15L; return (int) (h >>> 40) & mask; }

    public WorldChunk get(int x, int z) {
        long k = key(x, z);
        WorldChunk l = last;
        if (l != null && k == lastKey) return l;
        WorldChunk[] vs = values; long[] ks = keys; int mask = vs.length - 1;
        for (int i = slot(k, mask); ; i = i + 1 & mask) {
            WorldChunk v = vs[i];
            if (v == null) return null;
            if (ks[i] == k) { lastKey = k; return last = v; }
        }
    }

    public void put(int x, int z, WorldChunk chunk) {
        if (size * 2 >= values.length) grow();
        last = null;
        if (insert(key(x, z), chunk)) size++;
    }

    private boolean insert(long k, WorldChunk chunk) {
        int mask = values.length - 1, i = slot(k, mask);
        while (values[i] != null && keys[i] != k) i = i + 1 & mask;
        boolean added = values[i] == null;
        keys[i] = k; values[i] = chunk;
        return added;
    }

    private void grow() {
        long[] ks = keys; WorldChunk[] vs = values;
        keys = new long[ks.length * 2]; values = new WorldChunk[vs.length * 2];
        for (int i = 0; i < vs.length; i++) if (vs[i] != null) insert(ks[i], vs[i]);
    }

    public void remove(int x, int z) {
        last = null;
        long k = key(x, z); int mask = values.length - 1, i = slot(k, mask);
        while (values[i] != null && keys[i] != k) i = i + 1 & mask;
        if (values[i] == null) return;
        size--;
        // move later entries of the same run up, so that a lookup never stops at a hole
        for (int j = i + 1 & mask; values[j] != null; j = j + 1 & mask) {
            int home = slot(keys[j], mask);
            if ((j - home & mask) >= (j - i & mask)) { keys[i] = keys[j]; values[i] = values[j]; i = j; }
        }
        values[i] = null;
    }
}
