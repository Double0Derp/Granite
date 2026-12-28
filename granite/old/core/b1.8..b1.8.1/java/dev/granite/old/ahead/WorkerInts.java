package dev.granite.old.ahead;

import java.util.ArrayList;

/** The biome layers borrow their arrays from one shared, unguarded pool. Every worker thread gets its own instead. */
public final class WorkerInts {
    private static final ThreadLocal<WorkerInts> OWN = new ThreadLocal<WorkerInts>() { @Override protected WorkerInts initialValue() { return new WorkerInts(); } };
    private final ArrayList<int[]> small = new ArrayList<int[]>();
    private int used;

    public static int[] get(int size) {
        if (size > 256) return new int[size];
        WorkerInts w = OWN.get();
        if (w.used == w.small.size()) w.small.add(new int[256]);
        return w.small.get(w.used++);
    }
    public static void next() { OWN.get().used = 0; }
    private WorkerInts() { }
}
