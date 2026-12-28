package dev.granite.old;

import net.minecraft.util.Long2ObjectHashMap;

/** The game's chunk map without a node per chunk to follow; the same chunk is asked for many times in a row. Main thread only, as before. */
public final class ChunkTable extends Long2ObjectHashMap {
    private long[] keys = new long[1024];
    private Object[] vals = new Object[1024];
    private int shift = 54, size, changes;
    private long lastKey;
    private Object last;

    private int home(long key) { return (int) (key * 0x9E3779B97F4A7C15L >>> shift); }

    /** Grows with every chunk that comes or goes. */
    public int changes() { return changes; }

    @Override public Object get(long key) {
        Object l = last;
        if (l != null && key == lastKey) return l;
        int mask = vals.length - 1;
        for (int i = home(key); ; i = i + 1 & mask) {
            Object v = vals[i];
            if (v == null) return null;
            if (keys[i] == key) { lastKey = key; last = v; return v; }
        }
    }
    @Override public boolean contains(long key) { return get(key) != null; }

    @Override public void put(long key, Object value) {
        if (value == null) { remove(key); return; }
        if (size * 2 >= vals.length) grow();
        int mask = vals.length - 1, i = home(key);
        while (vals[i] != null && keys[i] != key) i = i + 1 & mask;
        if (vals[i] == null) size++;
        keys[i] = key; vals[i] = value; last = null; changes++;
    }

    @Override public Object remove(long key) {
        int mask = vals.length - 1, i = home(key);
        while (vals[i] != null && keys[i] != key) i = i + 1 & mask;
        Object old = vals[i];
        if (old == null) return null;
        // Close the gap, so that later entries of the same run are still found.
        for (int j = i + 1 & mask; vals[j] != null; j = j + 1 & mask) {
            if ((j - home(keys[j]) & mask) >= (j - i & mask)) { keys[i] = keys[j]; vals[i] = vals[j]; i = j; }
        }
        vals[i] = null; last = null; size--; changes++;
        return old;
    }

    private void grow() {
        long[] k = keys; Object[] v = vals;
        keys = new long[k.length * 2]; vals = new Object[k.length * 2]; shift--;
        int mask = vals.length - 1;
        for (int n = 0; n < v.length; n++) if (v[n] != null) {
            int i = home(k[n]);
            while (vals[i] != null) i = i + 1 & mask;
            keys[i] = k[n]; vals[i] = v[n];
        }
    }
}
