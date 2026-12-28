package dev.granite.old.ahead;

import java.util.Random;

/** java.util.Random's numbers without its atomics, and its state can be read, so it can be handed from one generator to another. */
public final class SeedRandom extends Random {
    private static final long MASK = (1L << 48) - 1;
    private long state;
    private double spare;
    private boolean hasSpare;

    public SeedRandom(long seed) { super(0L); this.setSeed(seed); }

    public long state() { return this.state; }
    public void state(long state) { this.state = state; this.hasSpare = false; }

    @Override public void setSeed(long seed) { this.state = (seed ^ 0x5DEECE66DL) & MASK; this.hasSpare = false; }
    @Override protected int next(int bits) {
        this.state = this.state * 0x5DEECE66DL + 0xBL & MASK;
        return (int) (this.state >>> 48 - bits);
    }
    @Override public int nextInt() { return this.next(32); }
    @Override public int nextInt(int bound) {
        if (bound <= 0) throw new IllegalArgumentException("bound must be positive");
        int r = this.next(31), m = bound - 1;
        if ((bound & m) == 0) return (int) (bound * (long) r >> 31);
        for (int u = r; u - (r = u % bound) + m < 0; u = this.next(31)) { }
        return r;
    }
    @Override public long nextLong() { return ((long) this.next(32) << 32) + this.next(32); }
    @Override public boolean nextBoolean() { return this.next(1) != 0; }
    @Override public float nextFloat() { return this.next(24) / (float) (1 << 24); }
    @Override public double nextDouble() { return (((long) this.next(26) << 27) + this.next(27)) * 0x1.0p-53; }
    @Override public double nextGaussian() {
        if (this.hasSpare) { this.hasSpare = false; return this.spare; }
        double a, b, s;
        do { a = 2 * this.nextDouble() - 1; b = 2 * this.nextDouble() - 1; s = a * a + b * b; } while (s >= 1 || s == 0);
        double m = StrictMath.sqrt(-2 * StrictMath.log(s) / s);
        this.spare = b * m; this.hasSpare = true;
        return a * m;
    }
}
