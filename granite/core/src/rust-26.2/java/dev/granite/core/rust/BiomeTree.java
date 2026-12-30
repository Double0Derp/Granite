package dev.granite.core.rust;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.biome.Climate;

/** A copy of one Climate.RTree inside the Rust library. Minecraft makes a few of them when a world loads and keeps them. */
public final class BiomeTree {
    private static final int WIDTH = 8, DIMS = 7, SIZE = 1 + WIDTH * (1 + DIMS * 2);

    private final long address;
    private final Object[] values;
    private final ThreadLocal<int[]> last = ThreadLocal.withInitial(() -> new int[]{-1});

    private BiomeTree(long address, Object[] values) {
        this.address = address;
        this.values = values;
    }

    /** Null where Rust can't take over. */
    public static BiomeTree create(Object root) {
        if (Native.TREE == null) return null;
        try {
            List<Object> branches = new ArrayList<>(), values = new ArrayList<>();
            if (children(root) == null) return null; // a single biome
            branches.add(root);
            List<int[]> data = new ArrayList<>();
            for (int b = 0; b < branches.size(); b++) {
                Object[] children = children(branches.get(b));
                if (children.length > WIDTH) return null;
                int[] out = new int[SIZE];
                out[0] = children.length;
                for (int c = 0; c < children.length; c++) {
                    int at = 1 + c * (1 + DIMS * 2);
                    if (children(children[c]) != null) {
                        out[at] = branches.size();
                        branches.add(children[c]);
                    } else {
                        out[at] = ~values.size();
                        values.add(get(children[c], "value"));
                    }
                    Climate.Parameter[] space = (Climate.Parameter[]) get(children[c], "parameterSpace");
                    if (space.length != DIMS) return null;
                    for (int d = 0; d < DIMS; d++) {
                        out[at + 1 + d * 2] = fit(space[d].min());
                        out[at + 2 + d * 2] = fit(space[d].max());
                    }
                }
                data.add(out);
            }
            MemorySegment all = Native.allocate(ValueLayout.JAVA_INT, (long) data.size() * SIZE);
            for (int b = 0; b < data.size(); b++) MemorySegment.copy(data.get(b), 0, all, ValueLayout.JAVA_INT, (long) b * SIZE * 4, SIZE);
            long address = (long) Native.TREE.invokeExact(all, (long) data.size() * SIZE, data.size(), values.size());
            return address == 0 ? null : new BiomeTree(address, values.toArray());
        } catch (Throwable t) {
            System.out.println("[Granite] Biome lookup stays in Java: " + t);
            return null;
        }
    }

    /** Returns null if the point is outside of what the copy can hold. */
    public Object search(Climate.TargetPoint t) {
        long a = t.temperature(), b = t.humidity(), c = t.continentalness(), d = t.erosion(), e = t.depth(), f = t.weirdness();
        if (!(fits(a) & fits(b) & fits(c) & fits(d) & fits(e) & fits(f))) return null;
        int[] last = this.last.get();
        int found;
        try {
            found = (int) Native.BIOME.invokeExact(this.address, (int) a, (int) b, (int) c, (int) d, (int) e, (int) f, last[0]);
        } catch (Throwable x) {
            throw new IllegalStateException(x);
        }
        last[0] = found;
        return this.values[found];
    }

    /** Far from the limits of int, so that differences fit as well. Minecraft's own values stay within 100,000. */
    private static boolean fits(long v) { return v > -500_000_000L && v < 500_000_000L; }

    private static int fit(long v) {
        if (!fits(v)) throw new IllegalArgumentException("a biome's climate is out of range");
        return (int) v;
    }

    private static Object[] children(Object node) throws ReflectiveOperationException {
        return node.getClass().getSimpleName().equals("SubTree") ? (Object[]) get(node, "children") : null;
    }

    private static Object get(Object o, String name) throws ReflectiveOperationException {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
}
