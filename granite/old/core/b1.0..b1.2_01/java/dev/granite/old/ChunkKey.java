package dev.granite.old;

public final class ChunkKey {
    public static long of(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
    /** for a key of the game's own chunk map */
    public static long of(Object pos) { return of(((Position) pos).granite$x(), ((Position) pos).granite$z()); }
    /** added to the game's key class, which is hidden */
    public interface Position { int granite$x(); int granite$z(); }
    /** Finds the same entry in the game's map as the game's key, which is hidden: same hash, and equal to it. */
    public static Object object(int x, int z) { return new Same(x, z); }

    private static final class Same {
        final int x, z;
        Same(int x, int z) { this.x = x; this.z = z; }
        @Override public int hashCode() { return x << 16 ^ z; }
        @Override public boolean equals(Object o) { return o instanceof Position && ((Position) o).granite$x() == x && ((Position) o).granite$z() == z; }
    }
    private ChunkKey() { }
}
