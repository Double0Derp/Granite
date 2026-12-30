package dev.granite.core.rust;

import dev.granite.core.mixin.NoiseInterpolatorAccessor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;

/**
 * What Rust has to calculate for each block of one dimension: Minecraft's density formula from the point where the noise grid is
 * interpolated. It is read from the loaded formula, so datapacks work too, as long as they only use arithmetic after that point.
 * Anything else makes {@link #create} return null, and that dimension stays in Java.
 */
public final class TerrainPlan {
    private static final class Unsupported extends RuntimeException {
        Unsupported(String what) { super(what, null, false, false); }
    }

    private final List<int[]> code = new ArrayList<>();
    private final List<Double> consts = new ArrayList<>();
    private final Map<DensityFunction, Integer> done = new IdentityHashMap<>();
    /** The functions whose values are interpolated, in the order that the code numbers them. */
    private final List<DensityFunction> inputs = new ArrayList<>();
    private boolean blockwise;

    final int density, toggle, ridged;
    final DensityFunction gap;
    final MemorySegment codeSegment, constSegment;
    /** For each input, the place of its interpolator in NoiseChunk's list; found with the first chunk. */
    private volatile int[] order;
    private volatile boolean broken;
    private final AtomicInteger chunks = new AtomicInteger();

    /** router: the formula with its noises set up, before C2ME compiles it. */
    public static TerrainPlan create(NoiseRouter router, boolean veins) {
        try {
            return new TerrainPlan(router, veins);
        } catch (Unsupported e) {
            System.out.println("[Granite] A dimension's terrain formula needs Java (" + e.getMessage() + "), so Rust leaves it alone.");
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.out.println("[Granite] Couldn't read a dimension's terrain formula, so Rust leaves it alone: " + e);
        }
        return null;
    }

    private TerrainPlan(NoiseRouter router, boolean veins) throws ReflectiveOperationException {
        this.density = this.compile(router.finalDensity());
        this.done.clear();
        this.blockwise = true; // Minecraft evaluates ore veins block by block, which rounds differently
        this.toggle = veins ? this.compile(router.veinToggle()) : -1;
        this.ridged = veins ? this.compile(router.veinRidged()) : -1;
        this.gap = router.veinGap();
        this.checkPositional(router.barrierNoise());
        this.checkPositional(this.gap);
        if (this.code.size() > 48) throw new Unsupported("it is too long");
        this.codeSegment = Native.allocate(ValueLayout.JAVA_INT, this.code.size() * 5L);
        for (int i = 0; i < this.code.size(); i++) {
            for (int j = 0; j < 5; j++) this.codeSegment.setAtIndex(ValueLayout.JAVA_INT, i * 5L + j, this.code.get(i)[j]);
        }
        this.constSegment = Native.allocate(ValueLayout.JAVA_DOUBLE, this.consts.size());
        for (int i = 0; i < this.consts.size(); i++) this.constSegment.setAtIndex(ValueLayout.JAVA_DOUBLE, i, this.consts.get(i));
    }

    int ops() { return this.code.size(); }
    int consts() { return this.consts.size(); }
    int inputs() { return this.inputs.size(); }

    // ---- reading the formula

    private int emit(int kind, int a, int b, int c) {
        this.code.add(new int[]{kind, this.code.size(), a, b, c});
        return this.code.size() - 1;
    }

    private int constant(double... values) {
        for (double v : values) this.consts.add(v);
        return this.consts.size() - values.length;
    }

    private static Object get(Object record, String name) throws ReflectiveOperationException {
        Method m = record.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(record);
    }

    private static DensityFunction function(Object record, String name) throws ReflectiveOperationException {
        return (DensityFunction) get(record, name);
    }

    private static double number(Object record, String name) throws ReflectiveOperationException {
        return (double) get(record, name);
    }

    private int compile(DensityFunction f) throws ReflectiveOperationException {
        Integer known = this.done.get(f);
        if (known != null) return known;
        int at = this.compileNew(f);
        this.done.put(f, at);
        return at;
    }

    private int compileNew(DensityFunction f) throws ReflectiveOperationException {
        if (f instanceof DensityFunctions.HolderHolder h) return this.compile(((Holder<DensityFunction>) h.function()).value());
        switch (f.getClass().getName().substring(f.getClass().getName().lastIndexOf('$') + 1)) {
            case "Constant": return this.emit(2, this.constant(number(f, "value")), 0, 0);
            case "Marker": {
                DensityFunction inner = function(f, "wrapped");
                if (!get(f, "type").toString().equals("Interpolated")) return this.compile(inner); // the others only save work
                int input = this.inputs.indexOf(inner);
                if (input < 0) {
                    input = this.inputs.size();
                    this.inputs.add(inner);
                }
                return this.emit(this.blockwise ? 1 : 0, input, 0, 0);
            }
            case "Ap2": {
                int kind = switch (get(f, "type").toString()) {
                    case "ADD" -> 3;
                    case "MUL" -> 4;
                    case "MIN" -> 5;
                    case "MAX" -> 6;
                    default -> throw new Unsupported("operation " + get(f, "type"));
                };
                int a = this.compile(function(f, "argument1"));
                return this.emit(kind, a, this.compile(function(f, "argument2")), 0);
            }
            case "MulOrAdd": {
                int a = this.compile(function(f, "input"));
                return this.emit(get(f, "specificType").toString().equals("ADD") ? 7 : 8, a, this.constant(number(f, "argument")), 0);
            }
            case "Mapped": {
                int kind = switch (get(f, "type").toString()) {
                    case "ABS" -> 9;
                    case "SQUARE" -> 10;
                    case "CUBE" -> 11;
                    case "HALF_NEGATIVE" -> 12;
                    case "QUARTER_NEGATIVE" -> 13;
                    case "INVERT" -> 14;
                    case "SQUEEZE" -> 15;
                    default -> throw new Unsupported("operation " + get(f, "type"));
                };
                return this.emit(kind, this.compile(function(f, "input")), 0, 0);
            }
            case "Clamp": {
                int a = this.compile(function(f, "input"));
                return this.emit(16, a, this.constant(number(f, "minValue"), number(f, "maxValue")), 0);
            }
            case "RangeChoice": {
                int a = this.compile(function(f, "input"));
                int in = this.compile(function(f, "whenInRange")), out = this.compile(function(f, "whenOutOfRange"));
                int pair = this.emit(19, in, 0, 0);
                this.emit(19, out, 0, 0);
                return this.emit(17, a, this.constant(number(f, "minInclusive"), number(f, "maxExclusive")), pair);
            }
            case "YClampedGradient":
                return this.emit(18, this.constant((int) get(f, "fromY"), (int) get(f, "toY"), number(f, "fromValue"), number(f, "toValue")), 0, 0);
            default: throw new Unsupported(f.getClass().getSimpleName() + " for every block");
        }
    }

    /** Functions that Java still calls get a plain position, so they must not read values that only exist while a chunk is filled. */
    private void checkPositional(DensityFunction f) {
        f.mapAll(new DensityFunction.Visitor() {
            @Override public DensityFunction apply(DensityFunction g) {
                if (g instanceof DensityFunctions.MarkerOrMarked m && m.type().toString().matches("Interpolated|CacheAllInCell"))
                    throw new Unsupported("interpolated barriers or veins");
                return g;
            }
        });
    }

    // ---- finding the interpolators

    /**
     * NoiseChunk keeps its interpolators in a list, and other mods replace the functions in it with faster ones. So they are matched by
     * what they return. The order is the same for every chunk; that is checked again now and then.
     */
    int[] order(NoiseChunk chunk, List<NoiseChunk.NoiseInterpolator> interpolators, int minX, int minZ, int minY, int height) {
        if (this.broken) return null;
        int[] known = this.order;
        int n = this.chunks.getAndIncrement();
        if (known != null && known.length > 0 && n >= 32 && n % 256 != 0) return known;
        int[] found = new int[this.inputs.size()];
        for (int i = 0; i < found.length; i++) {
            found[i] = this.find(this.inputs.get(i), interpolators, minX, minZ, minY, height, known == null ? -1 : known[i]);
            if (found[i] < 0) {
                this.broken = true;
                System.out.println("[Granite] Another mod changes how terrain is interpolated, so Rust leaves this dimension alone.");
                return null;
            }
        }
        this.order = found;
        return found;
    }

    private int find(DensityFunction wanted, List<NoiseChunk.NoiseInterpolator> all, int minX, int minZ, int minY, int height, int expected) {
        List<Integer> left = new ArrayList<>();
        if (expected >= 0) {
            if (expected >= all.size()) return -1;
            left.add(expected);
        } else for (int i = 0; i < all.size(); i++) left.add(i);
        int probes = expected >= 0 ? 4 : 48;
        for (int p = 0; p < probes && !left.isEmpty(); p++) {
            var at = new DensityFunction.SinglePointContext(minX + (p * 4 & 12), minY + (int) ((p * 0.618034 + 0.1) % 1.0 * height), minZ + (p * 12 & 12));
            double value = wanted.compute(at);
            left.removeIf(i -> {
                double other = ((NoiseInterpolatorAccessor) all.get(i)).granite$noiseFiller().compute(at);
                return !(Math.abs(other - value) <= 1e-9 * Math.max(1, Math.abs(value)));
            });
        }
        return left.isEmpty() ? -1 : left.get(0);
    }
}
