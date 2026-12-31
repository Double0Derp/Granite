package dev.granite.core.rust;

import dev.granite.core.mixin.NoiseInterpolatorAccessor;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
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

    private final List<int[]> operations = new ArrayList<>();
    private final List<Double> consts = new ArrayList<>();
    private final Map<DensityFunction, Integer> done = new IdentityHashMap<>();
    /** The functions whose values are interpolated, in the order that the code numbers them. */
    private final List<DensityFunction> inputs = new ArrayList<>();
    private boolean blockwise;

    final int density, toggle, ridged;
    final DensityFunction gap;
    final Memory code, constants;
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
        if (this.operations.size() > 48) throw new Unsupported("it is too long");
        this.code = new Memory(this.operations.size() * 20L);
        for (int i = 0; i < this.operations.size(); i++) {
            for (int j = 0; j < 5; j++) this.code.putInt(i * 5L + j, this.operations.get(i)[j]);
        }
        this.constants = new Memory(this.consts.size() * 8L);
        for (int i = 0; i < this.consts.size(); i++) this.constants.putDouble(i, this.consts.get(i));
    }

    int ops() { return this.operations.size(); }
    int consts() { return this.consts.size(); }
    int inputs() { return this.inputs.size(); }

    // ---- reading the formula

    private int emit(int kind, int a, int b, int c) {
        this.operations.add(new int[]{kind, this.operations.size(), a, b, c});
        return this.operations.size() - 1;
    }

    private int constant(double... values) {
        for (double v : values) this.consts.add(v);
        return this.consts.size() - values.length;
    }

    /**
     * The numbers and functions inside a part of the formula, in the order Minecraft declares them. All parts are records. Their class and
     * field names differ between versions, but this order and the names used in datapacks don't.
     */
    private static <T> List<T> parts(Object record, Class<T> type) throws ReflectiveOperationException {
        List<T> out = new ArrayList<>();
        for (RecordComponent c : record.getClass().getRecordComponents()) {
            Method m = c.getAccessor();
            m.setAccessible(true);
            Object v = m.invoke(record);
            if (type.isInstance(v)) out.add(type.cast(v));
        }
        return out;
    }

    /** The name that datapacks use for this part, like "minecraft:add". */
    private static String name(DensityFunction f) {
        if (!f.getClass().isRecord()) throw new Unsupported(f.getClass().getSimpleName() + " for every block");
        try {
            return FormulaNames.of(f);
        } catch (UnsupportedOperationException e) {
            return "";
        }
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
        String name = name(f).replace("minecraft:", "");
        switch (name) {
            case "constant": return this.emit(2, this.constant(parts(f, Double.class).get(0)), 0, 0);
            case "interpolated": {
                DensityFunction inner = parts(f, DensityFunction.class).get(0);
                int input = this.inputs.indexOf(inner);
                if (input < 0) {
                    input = this.inputs.size();
                    this.inputs.add(inner);
                }
                return this.emit(this.blockwise ? 1 : 0, input, 0, 0);
            }
            // These only save work.
            case "flat_cache", "cache_2d", "cache_once", "cache_all_in_cell": return this.compile(parts(f, DensityFunction.class).get(0));
            case "add", "mul", "min", "max": {
                List<DensityFunction> functions = parts(f, DensityFunction.class);
                int a = this.compile(functions.get(0));
                if (functions.size() == 1) { // with a constant, which is the last number
                    List<Double> numbers = parts(f, Double.class);
                    if (!name.equals("add") && !name.equals("mul")) throw new Unsupported(name + " with a constant");
                    return this.emit(name.equals("add") ? 7 : 8, a, this.constant(numbers.get(numbers.size() - 1)), 0);
                }
                int b = this.compile(functions.get(1));
                return this.emit(name.equals("add") ? 3 : name.equals("mul") ? 4 : name.equals("min") ? 5 : 6, a, b, 0);
            }
            case "abs", "square", "cube", "half_negative", "quarter_negative", "invert", "squeeze": {
                int kind = 9 + List.of("abs", "square", "cube", "half_negative", "quarter_negative", "invert", "squeeze").indexOf(name);
                return this.emit(kind, this.compile(parts(f, DensityFunction.class).get(0)), 0, 0);
            }
            case "clamp": {
                int a = this.compile(parts(f, DensityFunction.class).get(0));
                List<Double> numbers = parts(f, Double.class);
                return this.emit(16, a, this.constant(numbers.get(0), numbers.get(1)), 0);
            }
            case "range_choice": {
                List<DensityFunction> functions = parts(f, DensityFunction.class);
                List<Double> numbers = parts(f, Double.class);
                int a = this.compile(functions.get(0)), in = this.compile(functions.get(1)), out = this.compile(functions.get(2));
                int pair = this.emit(19, in, 0, 0);
                this.emit(19, out, 0, 0);
                return this.emit(17, a, this.constant(numbers.get(0), numbers.get(1)), pair);
            }
            case "y_clamped_gradient": {
                List<Integer> heights = parts(f, Integer.class);
                List<Double> numbers = parts(f, Double.class);
                return this.emit(18, this.constant(heights.get(0), heights.get(1), numbers.get(0), numbers.get(1)), 0, 0);
            }
            default: throw new Unsupported((name.isEmpty() ? f.getClass().getSimpleName() : name) + " for every block");
        }
    }

    /** Functions that Java still calls get a plain position, so they must not read values that only exist while a chunk is filled. */
    private void checkPositional(DensityFunction f) {
        f.mapAll(new DensityFunction.Visitor() {
            @Override public DensityFunction apply(DensityFunction g) {
                if (g instanceof DensityFunctions.MarkerOrMarked && name(g).matches("minecraft:(interpolated|cache_all_in_cell)"))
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
