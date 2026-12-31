package dev.granite.core.rust;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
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
        if (!Native.AVAILABLE) return null;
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
                        values.add(value(children[c]));
                    }
                    Climate.Parameter[] space = (Climate.Parameter[]) find(children[c], Climate.Parameter[].class);
                    if (space.length != DIMS) return null;
                    for (int d = 0; d < DIMS; d++) {
                        out[at + 1 + d * 2] = fit(space[d].min());
                        out[at + 2 + d * 2] = fit(space[d].max());
                    }
                }
                data.add(out);
            }
            Memory all = new Memory(data.size() * SIZE * 4L);
            var ints = all.ints();
            for (int[] branch : data) ints.put(branch);
            long address = Native.biomeTree(all.address, (long) data.size() * SIZE, data.size(), values.size());
            java.lang.ref.Reference.reachabilityFence(all);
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
        int found = Native.biome(this.address, (int) a, (int) b, (int) c, (int) d, (int) e, (int) f, last[0]);
        last[0] = found;
        return this.values[found];
    }

    /** Far from the limits of int, so that differences fit as well. Minecraft's own values stay within 100,000. */
    private static boolean fits(long v) { return v > -500_000_000L && v < 500_000_000L; }

    private static int fit(long v) {
        if (!fits(v)) throw new IllegalArgumentException("a biome's climate is out of range");
        return (int) v;
    }

    // The fields are found by type: their names differ between versions.

    /** A branch's children; null for a leaf. */
    private static Object[] children(Object node) throws ReflectiveOperationException {
        for (Field f : fields(node)) {
            if (f.getType().isArray() && f.getType() != Climate.Parameter[].class) return (Object[]) f.get(node);
        }
        return null;
    }

    private static Object value(Object leaf) throws ReflectiveOperationException {
        for (Field f : fields(leaf)) {
            if (f.getType() == Object.class) return f.get(leaf);
        }
        throw new NoSuchFieldException("a leaf without a value");
    }

    private static Object find(Object node, Class<?> type) throws ReflectiveOperationException {
        for (Field f : fields(node)) {
            if (f.getType() == type) return f.get(node);
        }
        throw new NoSuchFieldException(type.toString());
    }

    private static List<Field> fields(Object o) {
        List<Field> out = new ArrayList<>();
        for (Class<?> c = o.getClass(); c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                out.add(f);
            }
        }
        return out;
    }
}
