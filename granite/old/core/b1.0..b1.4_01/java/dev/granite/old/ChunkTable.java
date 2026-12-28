package dev.granite.old;

import net.minecraft.world.chunk.WorldChunk;

/**
 * Loaded chunks by position. The game's HashMap gets nearly the same hash for most chunks near each other, so its lookups
 * walk long chains; they were 40% of the start. Same content as the game's map, used only by the server thread.
 */
public final class ChunkTable {
    private long[] keys = new long[2048];
    private WorldChunk[] vals = new WorldChunk[2048];
    private int size;
    private long lastKey;
    private WorldChunk last;

    private static int slot(long key, int mask) {
        long h = key * 0x9E3779B97F4A7C15L;
        return (int) (h ^ h >>> 32) & mask;
    }

    public WorldChunk get(long key) {
        if (last != null && lastKey == key) return last;
        int mask = keys.length - 1;
        for (int i = slot(key, mask); vals[i] != null; i = i + 1 & mask) {
            if (keys[i] == key) { lastKey = key; return last = vals[i]; }
        }
        return null;
    }

    public void put(long key, WorldChunk chunk) {
        last = null;
        if (chunk == null) { remove(key); return; }
        if (size * 2 >= keys.length) grow();
        int mask = keys.length - 1, i = slot(key, mask);
        while (vals[i] != null && keys[i] != key) i = i + 1 & mask;
        if (vals[i] == null) size++;
        keys[i] = key; vals[i] = chunk;
    }

    public void remove(long key) {
        last = null;
        int mask = keys.length - 1, i = slot(key, mask);
        while (vals[i] != null && keys[i] != key) i = i + 1 & mask;
        if (vals[i] == null) return;
        size--;
        // close the gap, so later entries of the same chain are still found
        for (int j = i + 1 & mask; vals[j] != null; j = j + 1 & mask) {
            int home = slot(keys[j], mask);
            if ((j - home & mask) >= (j - i & mask)) { keys[i] = keys[j]; vals[i] = vals[j]; i = j; }
        }
        vals[i] = null;
    }

    private void grow() {
        long[] k = keys; WorldChunk[] v = vals;
        keys = new long[k.length * 2]; vals = new WorldChunk[k.length * 2]; size = 0;
        for (int i = 0; i < k.length; i++) if (v[i] != null) put(k[i], v[i]);
    }
}
