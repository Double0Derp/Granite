package dev.granite.old;

import java.util.AbstractMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * The game's chunk map is a HashMap keyed by x << 16 | z. Since Java 8 HashMap folds such a key down to x ^ z, so the whole
 * spawn area lands in a few buckets. This one spreads the same keys well and needs no boxing. Main thread only, as before.
 */
public final class ChunkTable extends AbstractMap<Integer, Object> {
    private int[] keys = new int[1024];
    private Object[] vals = new Object[1024];
    private int shift = 22, size, lastKey;
    private Object last;

    private int home(int key) { return key * 0x9E3779B9 >>> shift; }

    public Object at(int key) {
        Object l = last;
        if (l != null && key == lastKey) return l;
        int mask = vals.length - 1;
        for (int i = home(key); ; i = i + 1 & mask) {
            Object v = vals[i];
            if (v == null) return null;
            if (keys[i] == key) { lastKey = key; last = v; return v; }
        }
    }

    @Override public Object get(Object key) { return at((Integer) key); }
    @Override public boolean containsKey(Object key) { return at((Integer) key) != null; }
    @Override public int size() { return size; }

    @Override public Object put(Integer boxed, Object value) {
        if (value == null) return remove(boxed);
        if (size * 2 >= vals.length) grow();
        int key = boxed, mask = vals.length - 1, i = home(key);
        while (vals[i] != null && keys[i] != key) i = i + 1 & mask;
        Object old = vals[i];
        if (old == null) size++;
        keys[i] = key; vals[i] = value; last = null;
        return old;
    }

    @Override public Object remove(Object boxed) {
        int key = (Integer) boxed, mask = vals.length - 1, i = home(key);
        while (vals[i] != null && keys[i] != key) i = i + 1 & mask;
        Object old = vals[i];
        if (old == null) return null;
        // Close the gap, so that later entries of the same run are still found.
        for (int j = i + 1 & mask; vals[j] != null; j = j + 1 & mask) {
            if ((j - home(keys[j]) & mask) >= (j - i & mask)) { keys[i] = keys[j]; vals[i] = vals[j]; i = j; }
        }
        vals[i] = null; last = null; size--;
        return old;
    }

    @Override public void clear() { java.util.Arrays.fill(vals, null); size = 0; last = null; }

    private void grow() {
        int[] k = keys; Object[] v = vals;
        keys = new int[k.length * 2]; vals = new Object[k.length * 2]; shift--;
        int mask = vals.length - 1;
        for (int n = 0; n < v.length; n++) if (v[n] != null) {
            int i = home(k[n]);
            while (vals[i] != null) i = i + 1 & mask;
            keys[i] = k[n]; vals[i] = v[n];
        }
    }

    /** A copy: the game never walks this map, only another mod might. */
    @Override public Set<Map.Entry<Integer, Object>> entrySet() {
        Map<Integer, Object> m = new HashMap<Integer, Object>();
        for (int i = 0; i < vals.length; i++) if (vals[i] != null) m.put(keys[i], vals[i]);
        return m.entrySet();
    }
}
