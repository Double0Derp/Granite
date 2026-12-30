package dev.granite.core.rust;

import dev.granite.core.mixin.AquiferAccessor;
import dev.granite.core.mixin.BeardifierAccessor;
import dev.granite.core.mixin.NoiseChunkAccessor;
import dev.granite.core.mixin.NoiseInterpolatorAccessor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.material.MaterialRuleList;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;

/**
 * Fills a chunk with stone, water and caves. Java (or C2ME) fills the noise grid, Rust works out every block's density from it, and Java
 * places the blocks and applies Minecraft's rules for fluids and ore veins to those that Rust marked. All other blocks are plain stone.
 */
public final class TerrainFill {
    private static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT;
    private static final ValueLayout.OfLong LONG = ValueLayout.JAVA_LONG;
    private static final ValueLayout.OfDouble DOUBLE = ValueLayout.JAVA_DOUBLE;
    private static final MemorySegment KERNEL = Native.allocate(ValueLayout.JAVA_FLOAT, 13824);
    /** -Dgranite.rust.verify=true: also ask Minecraft about every block, and count the differences. */
    private static final boolean VERIFY = Boolean.getBoolean("granite.rust.verify");
    private static final LongAdder CHECKED = new LongAdder(), WRONG = new LongAdder();
    private static final int COPPER_MIN = 0, COPPER_MAX = 50, IRON_MIN = -60, IRON_MAX = -8; // OreVeinifier.VeinType

    static {
        float[] kernel = BeardifierAccessor.granite$kernel();
        MemorySegment.copy(kernel, 0, KERNEL, ValueLayout.JAVA_FLOAT, 0, kernel.length);
    }

    private static final class Buffers {
        final MemorySegment head = Native.allocate(INT, 24);
        MemorySegment noise = Native.allocate(DOUBLE, 1), beard = Native.allocate(INT, 1);
        MemorySegment density = Native.allocate(DOUBLE, 1), toggle = density, ridged = density, masks = Native.allocate(LONG, 1);

        static MemorySegment fit(MemorySegment s, ValueLayout layout, long count) {
            return s.byteSize() >= count * layout.byteSize() ? s : Native.allocate(layout, count);
        }
    }

    private static final ThreadLocal<Buffers> BUFFERS = ThreadLocal.withInitial(Buffers::new);

    private static final class Position implements DensityFunction.FunctionContext {
        int x, y, z;
        @Override public int blockX() { return this.x; }
        @Override public int blockY() { return this.y; }
        @Override public int blockZ() { return this.z; }
    }

    private TerrainFill() { }

    public static boolean available() {
        return Native.SLAB != null && !SharedConstants.DEBUG_AQUIFERS && !SharedConstants.DEBUG_ORE_VEINS
            && !SharedConstants.DEBUG_DISABLE_FLUID_GENERATION && !SharedConstants.DEBUG_ONLY_GENERATE_HALF_THE_WORLD
            && !SharedConstants.debugGenerateSquareTerrainWithoutNoise;
    }

    /** Returns false, with nothing changed, if this chunk has to be filled by Java. */
    public static boolean fill(TerrainPlan plan, NoiseChunk noise, ChunkAccess chunk, BlockState stone, DensityFunction gap, PositionalRandomFactory oreRandom,
                               int cellMinY, int cellsY) {
        NoiseChunkAccessor access = (NoiseChunkAccessor) noise;
        boolean veins = plan.toggle >= 0;
        // A mod that adds or removes a block rule needs the original loop.
        if (!(access.granite$blockStateRule() instanceof MaterialRuleList rules) || rules.materialRuleList().length != (veins ? 2 : 1)) return false;
        if (access.granite$beardifier().getClass() != Beardifier.class) return false;
        int w = access.granite$cellWidth(), h = access.granite$cellHeight(), cells = 16 / w, blocks = w * w * h;
        if (blocks > 256 || access.granite$cellCountXZ() != cells) return false;
        int minX = chunk.getPos().getMinBlockX(), minZ = chunk.getPos().getMinBlockZ(), minY = cellMinY * h;
        List<NoiseChunk.NoiseInterpolator> interpolators = access.granite$interpolators();
        int[] order = plan.order(noise, interpolators, minX, minZ, minY, cellsY * h);
        if (order == null) return false;
        NoiseInterpolatorAccessor[] inputs = new NoiseInterpolatorAccessor[order.length];
        for (int i = 0; i < order.length; i++) {
            inputs[i] = (NoiseInterpolatorAccessor) interpolators.get(order[i]);
            if (inputs[i].granite$slice0().length != cells + 1 || inputs[i].granite$slice0()[0].length != cellsY + 1) return false;
        }

        Buffers b = BUFFERS.get();
        int slabCells = cells * cellsY;
        long slabBlocks = (long) slabCells * blocks;
        int column = cellsY + 1;
        b.noise = Buffers.fit(b.noise, DOUBLE, 2L * order.length * (cells + 1) * column);
        b.density = Buffers.fit(b.density, DOUBLE, slabBlocks);
        b.toggle = Buffers.fit(b.toggle, DOUBLE, veins ? slabBlocks : 1);
        b.ridged = Buffers.fit(b.ridged, DOUBLE, veins ? slabBlocks : 1);
        b.masks = Buffers.fit(b.masks, LONG, slabCells * 8L);
        int pieces = 0, junctions = 0;
        BeardifierAccessor beard = (BeardifierAccessor) access.granite$beardifier();
        if (beard.granite$affectedBox() != null) {
            pieces = beard.granite$pieces().size();
            junctions = beard.granite$junctions().size();
            writeBeard(b, beard);
        }
        int[] head = {w, h, cellsY, cells, order.length, plan.ops(), plan.consts(), plan.density, plan.toggle, plan.ridged,
            0, minY, minZ, pieces, junctions, COPPER_MIN, COPPER_MAX, IRON_MIN, IRON_MAX};
        for (int i = 0; i < head.length; i++) b.head.setAtIndex(INT, i, head[i]);

        Placer placer = new Placer(chunk, noise.aquifer(), stone, gap, oreRandom);
        noise.initializeForFirstCellX();
        for (int cellX = 0; cellX < cells; cellX++) {
            noise.advanceCellX(cellX);
            long at = 0;
            for (NoiseInterpolatorAccessor input : inputs) {
                for (int side = 0; side < 2; side++) {
                    double[][] slice = side == 0 ? input.granite$slice0() : input.granite$slice1();
                    for (int z = 0; z <= cells; z++, at += column * 8L) MemorySegment.copy(slice[z], 0, b.noise, DOUBLE, at, column);
                }
            }
            b.head.setAtIndex(INT, 10, minX + cellX * w);
            int status;
            try {
                status = (int) Native.SLAB.invokeExact(b.head, plan.codeSegment, plan.constSegment, b.noise, b.beard, KERNEL, b.density, b.toggle, b.ridged, b.masks);
            } catch (Throwable t) {
                throw new IllegalStateException(t);
            }
            if (status != 0) throw new IllegalStateException("Granite's Rust library refused a chunk: " + status);
            BlockState[] expected = VERIFY ? original(noise, access, w, h, cells, cellsY, cellMinY, minX, minZ, cellX, stone) : null;
            placer.place(b, w, h, cells, cellsY, minX + cellX * w, minY, minZ, expected);
            noise.swapSlices();
        }
        noise.stopInterpolation();
        if (VERIFY && CHECKED.sum() % (1 << 24) < 100_000) System.out.println("[Granite] Verified " + CHECKED.sum() + " blocks, " + WRONG.sum() + " different");
        return true;
    }

    private static void writeBeard(Buffers b, BeardifierAccessor beard) {
        BoundingBox all = beard.granite$affectedBox();
        List<Beardifier.Rigid> pieces = beard.granite$pieces();
        List<JigsawJunction> junctions = beard.granite$junctions();
        b.beard = Buffers.fit(b.beard, INT, 6 + pieces.size() * 8L + junctions.size() * 3L);
        int i = 0;
        for (int v : new int[]{all.minX(), all.minY(), all.minZ(), all.maxX(), all.maxY(), all.maxZ()}) b.beard.setAtIndex(INT, i++, v);
        for (Beardifier.Rigid p : pieces) {
            BoundingBox box = p.box();
            int kind = switch (p.terrainAdjustment()) {
                case NONE -> 0;
                case BURY -> 1;
                case BEARD_THIN -> 2;
                case BEARD_BOX -> 3;
                case ENCAPSULATE -> 4;
            };
            for (int v : new int[]{kind, box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(), box.minY() + p.groundLevelDelta()}) b.beard.setAtIndex(INT, i++, v);
        }
        for (JigsawJunction j : junctions) {
            b.beard.setAtIndex(INT, i++, j.getSourceX());
            b.beard.setAtIndex(INT, i++, j.getSourceGroundY());
            b.beard.setAtIndex(INT, i++, j.getSourceZ());
        }
    }

    /** Places the blocks of a slab in Minecraft's order. */
    private static final class Placer {
        final ChunkAccess chunk;
        final Aquifer aquifer;
        final BlockState stone, air = Blocks.AIR.defaultBlockState();
        final DensityFunction gap;
        final PositionalRandomFactory oreRandom;
        final Heightmap oceanFloor, worldSurface;
        /** Columns whose top is found: blocks below it can't change a heightmap. */
        final boolean[] topped = new boolean[256];
        final int airAbove;
        final Position pos = new Position();
        final BlockPos.MutableBlockPos blockPos = new BlockPos.MutableBlockPos();

        Placer(ChunkAccess chunk, Aquifer aquifer, BlockState stone, DensityFunction gap, PositionalRandomFactory oreRandom) {
            this.chunk = chunk;
            this.aquifer = aquifer;
            this.stone = stone;
            this.gap = gap;
            this.oreRandom = oreRandom;
            this.oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
            this.worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
            this.airAbove = aquifer instanceof AquiferAccessor a ? a.granite$skipSamplingAboveY() : Integer.MAX_VALUE;
        }

        void place(Buffers b, int w, int h, int cells, int cellsY, int x0, int minY, int minZ, BlockState[] expected) {
            int layer = w * w, blocks = layer * h;
            for (int cz = 0; cz < cells; cz++) {
                int z0 = minZ + cz * w;
                int sectionIndex = -1;
                LevelChunkSection section = null;
                for (int cy = cellsY - 1; cy >= 0; cy--) {
                    int cell = cz * cellsY + cy;
                    int i = 0;
                    for (int yInCell = h - 1; yInCell >= 0; yInCell--) {
                        int y = minY + cy * h + yInCell;
                        if (sectionIndex != this.chunk.getSectionIndex(y)) {
                            sectionIndex = this.chunk.getSectionIndex(y);
                            section = this.chunk.getSection(sectionIndex);
                        }
                        // Bits of this layer; w * w is 16 or 64, so they never cross two words.
                        int shift = i & 63;
                        long all = layer == 64 ? -1L : (1L << layer) - 1;
                        long open = b.masks.getAtIndex(LONG, cell * 8L + (i >> 6)) >>> shift & all;
                        long vein = b.masks.getAtIndex(LONG, cell * 8L + 4 + (i >> 6)) >>> shift & all;
                        if (open == all && vein == 0 && y > this.airAbove && this.isAir(x0, y, z0) && expected == null) {
                            i += layer;
                            continue;
                        }
                        for (int x = 0; x < w; x++) {
                            for (int z = 0; z < w; z++, i++, open >>>= 1, vein >>>= 1) {
                                BlockState state = this.stone;
                                boolean fluid = false;
                                if (((open | vein) & 1) != 0) {
                                    this.pos.x = x0 + x;
                                    this.pos.y = y;
                                    this.pos.z = z0 + z;
                                    long index = (long) cell * blocks + i;
                                    state = (open & 1) != 0 ? this.aquifer.computeSubstance(this.pos, b.density.getAtIndex(DOUBLE, index)) : null;
                                    fluid = state != null && this.aquifer.shouldScheduleFluidUpdate();
                                    if (state == null && (vein & 1) != 0) state = this.vein(b.toggle.getAtIndex(DOUBLE, index), b.ridged.getAtIndex(DOUBLE, index));
                                    if (state == null) state = this.stone;
                                }
                                if (expected != null) {
                                    CHECKED.increment();
                                    if (expected[(int) ((long) cell * blocks + i)] != state) WRONG.increment();
                                }
                                if (state == this.air) continue;
                                int cx = x0 + x & 15, zc = z0 + z & 15;
                                section.setBlockState(cx, y & 15, zc, state, false);
                                int col = cx << 4 | zc;
                                if (!this.topped[col]) {
                                    this.oceanFloor.update(cx, y, zc, state);
                                    this.worldSurface.update(cx, y, zc, state);
                                    this.topped[col] = this.oceanFloor.getFirstAvailable(cx, zc) > y && this.worldSurface.getFirstAvailable(cx, zc) > y;
                                }
                                if (fluid && !state.getFluidState().isEmpty()) this.chunk.markPosForPostProcessing(this.blockPos.set(x0 + x, y, z0 + z));
                            }
                        }
                    }
                }
            }
        }

        /** Above the surface, the fluid depends on the height alone. */
        private boolean isAir(int x, int y, int z) {
            this.pos.x = x;
            this.pos.y = y;
            this.pos.z = z;
            return this.aquifer.computeSubstance(this.pos, -1.0) == this.air;
        }

        /** OreVeinifier's rule, for a block that Rust found inside a vein's area. */
        private BlockState vein(double toggle, double ridged) {
            boolean copper = toggle > 0.0;
            RandomSource random = this.oreRandom.at(this.pos.x, this.pos.y, this.pos.z);
            if (random.nextFloat() > 0.7F || ridged >= 0.0) return null;
            double richness = Mth.clampedMap(Math.abs(toggle), 0.4F, 0.6F, 0.1F, 0.3F);
            if (random.nextFloat() < richness && this.gap.compute(this.pos) > -0.3F) {
                boolean raw = random.nextFloat() < 0.02F;
                return (copper ? raw ? Blocks.RAW_COPPER_BLOCK : Blocks.COPPER_ORE : raw ? Blocks.RAW_IRON_BLOCK : Blocks.DEEPSLATE_IRON_ORE).defaultBlockState();
            }
            return (copper ? Blocks.GRANITE : Blocks.TUFF).defaultBlockState();
        }
    }

    /** What Minecraft's own loop returns for the same slab. */
    private static BlockState[] original(NoiseChunk noise, NoiseChunkAccessor access, int w, int h, int cells, int cellsY, int cellMinY, int minX, int minZ, int cellX, BlockState stone) {
        BlockState[] out = new BlockState[cells * cellsY * w * w * h];
        for (int cz = 0; cz < cells; cz++) for (int cy = cellsY - 1; cy >= 0; cy--) {
            noise.selectCellYZ(cy, cz);
            int i = (cz * cellsY + cy) * w * w * h;
            for (int y = h - 1; y >= 0; y--) {
                noise.updateForY((cellMinY + cy) * h + y, (double) y / h);
                for (int x = 0; x < w; x++) {
                    noise.updateForX(minX + cellX * w + x, (double) x / w);
                    for (int z = 0; z < w; z++) {
                        noise.updateForZ(minZ + cz * w + z, (double) z / w);
                        BlockState s = access.granite$interpolatedState();
                        out[i++] = s == null ? stone : s;
                    }
                }
            }
        }
        return out;
    }
}
