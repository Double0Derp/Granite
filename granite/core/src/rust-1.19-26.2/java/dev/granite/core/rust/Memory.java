package dev.granite.core.rust;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Memory that both Java and Rust can use. Java frees it when this object is no longer used. */
final class Memory {
    private final int size;
    final ByteBuffer bytes;
    final long address;

    Memory(long size) {
        if (size > Integer.MAX_VALUE - 64) throw new IllegalArgumentException("too much memory");
        this.size = (int) Math.max(8, size);
        this.bytes = ByteBuffer.allocateDirect(this.size + 64).order(ByteOrder.nativeOrder());
        // Aligned to 64 bytes, for the processor's sake.
        long start = Native.address(this.bytes);
        int skip = (int) (-start & 63);
        this.address = start + skip;
        this.bytes.position(skip);
        ByteBuffer aligned = this.bytes.slice().order(ByteOrder.nativeOrder());
        this.view = aligned;
    }

    private final ByteBuffer view;

    static Memory fit(Memory m, long size) { return m != null && m.size >= size ? m : new Memory(size); }

    void putInt(long i, int v) { this.view.putInt((int) i * 4, v); }
    void putDouble(long i, double v) { this.view.putDouble((int) i * 8, v); }
    double getDouble(long i) { return this.view.getDouble((int) i * 8); }
    long getLong(long i) { return this.view.getLong((int) i * 8); }
    java.nio.DoubleBuffer doubles() { return this.view.asDoubleBuffer(); }
    java.nio.FloatBuffer floats() { return this.view.asFloatBuffer(); }
    java.nio.IntBuffer ints() { return this.view.asIntBuffer(); }
}
