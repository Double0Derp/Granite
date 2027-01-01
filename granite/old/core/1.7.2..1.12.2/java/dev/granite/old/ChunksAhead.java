package dev.granite.old;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.PriorityQueue;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.World;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;
import net.minecraft.world.gen.chunk.ProtoChunk;

/**
 * Prepares chunks on worker threads before the server thread asks for them: reads saved ones, makes the bare terrain of new ones.
 * The surface layer, caves, structures, decoration, light and everything else that shares state stays on the server thread, in the
 * original order. (Biomes change their own surface blocks while the surface is built, so that part can't run next to anything else.)
 * One per world; all methods except the workers' are for the server thread only.
 */
public final class ChunksAhead {
    public static final boolean ON = Options.on("chunks-ahead");
    /** The prepared chunk the server thread is loading now; the storage and the generator pick their part from it. */
    private static Task current;

    /** Implemented by the chunk storage. */
    public interface Storage {
        /** Reads a chunk from its region file, null if it has none. Any thread. */
        NbtCompound granite$read(int x, int z) throws Exception;
        /** True while a newer version of the chunk may not be in the file yet. */
        boolean granite$unwritten(int x, int z);
    }
    /** Implemented by the overworld generator. */
    public interface Terrain { void granite$worker(BiomeSource own); }
    /** Implemented by the chunk cache. */
    public interface Owner {
        ChunksAhead granite$ahead();
        boolean granite$loaded(int x, int z);
    }

    private static final int NEW = 0, RUNNING = 1, DONE = 2, FAILED = 3, CANCELLED = 4;
    private static final class Task implements Comparable<Task> {
        static long count;
        final ChunksAhead ahead; final int x, z; final boolean guess; final long order = count++;
        int state; NbtCompound nbt; ProtoChunk blocks; Biome[] biomes;
        Task(ChunksAhead ahead, int x, int z, boolean guess) { this.ahead = ahead; this.x = x; this.z = z; this.guess = guess; }
        public int compareTo(Task o) { return guess != o.guess ? (guess ? 1 : -1) : Long.compare(order, o.order); }
        synchronized boolean start() {
            if (state != NEW) return false;
            state = RUNNING; return true;
        }
        synchronized void end(int s) { state = s; notifyAll(); }
        /** Server thread: true if the result can be used. Work nobody has started is left to the server thread. */
        synchronized boolean claim() {
            if (state == NEW) state = CANCELLED;
            boolean interrupted = false;
            while (state == RUNNING) try { wait(); } catch (InterruptedException e) { interrupted = true; }
            if (interrupted) Thread.currentThread().interrupt();
            return state == DONE;
        }
    }

    private static final int WINDOW = 96, MAX = 512;
    private final World world; private final Owner owner; private final Storage storage; private final boolean terrain;
    private final LinkedHashMap<Long, Task> tasks = new LinkedHashMap<Long, Task>();
    private final ArrayDeque<long[]> plan = new ArrayDeque<long[]>();  // a long known list, prepared a part at a time to save memory

    private ChunksAhead(World world, Owner owner, Storage storage, boolean terrain) {
        this.world = world; this.owner = owner; this.storage = storage; this.terrain = terrain;
    }

    public static ChunksAhead create(World world, Owner owner, Object storage, ChunkGenerator generator) {
        if (!ON || !(storage instanceof Storage)) return null;
        // Other generators (flat, nether, end) keep making their chunks on the server thread.
        boolean terrain = generator != null && generator.getClass() == OverworldChunkGenerator.class && world.getBiomeSource().getClass() == BiomeSource.class;
        return new ChunksAhead(world, owner, (Storage) storage, terrain);
    }

    private static long key(int x, int z) { return x & 0xFFFFFFFFL | (long) z << 32; }

    /** Chunks that will be loaded soon; a guess waits until nothing else is to do. */
    public void want(int x, int z, boolean guess) {
        Long k = key(x, z);
        if (owner.granite$loaded(x, z) || tasks.containsKey(k) || storage.granite$unwritten(x, z)) return;
        if (tasks.size() >= MAX) {  // forget the oldest: nobody came for it
            Iterator<Task> i = tasks.values().iterator(); Task old = i.next(); i.remove();
            synchronized (old) { if (old.state == NEW) old.state = CANCELLED; }
        }
        Task t = new Task(this, x, z, guess); tasks.put(k, t); Workers.add(t);
    }

    /** The square of chunks around the spawn point in the order the server loads it. */
    public void spawn(int blockX, int blockZ) {
        int r = 192;
        for (int dx = -r; dx <= r; dx += 16) for (int dz = -r; dz <= r; dz += 16) plan.add(new long[]{blockX + dx >> 4, blockZ + dz >> 4});
        refill();
    }

    private void refill() {
        while (!plan.isEmpty() && tasks.size() < WINDOW) { long[] p = plan.poll(); want((int) p[0], (int) p[1], false); }
    }

    /** A chunk was saved, so what was read before is old. */
    public void drop(int x, int z) {
        Task t = tasks.remove(key(x, z));
        if (t != null) synchronized (t) { if (t.state == NEW) t.state = CANCELLED; }
    }

    /** The server thread starts loading this chunk. */
    public void begin(int x, int z) {
        Task t = tasks.remove(key(x, z));
        current = t != null && t.claim() ? t : null;
        if (!plan.isEmpty()) refill();
    }

    private static Task current(World world, int x, int z) {
        Task t = current;
        return t != null && t.x == x && t.z == z && (world == null || t.ahead.world == world) ? t : null;
    }
    public static boolean ready(Storage s, int x, int z) { Task t = current(null, x, z); return t != null && t.ahead.storage == s; }
    public static NbtCompound saved() { return current.nbt; }
    /** The generator starts making this chunk: its bare terrain, or null if it has to make that itself. */
    public static ProtoChunk terrain(World world, int x, int z) {
        Task t = current(world, x, z);
        return t == null ? null : t.blocks;
    }
    /** The biomes that go with terrain(), and the prepared chunk is used up. */
    public static Biome[] biomes() {
        Biome[] b = current.biomes; current = null;
        return b;
    }

    private static final class Workers extends Thread {
        private static final PriorityQueue<Task> QUEUE = new PriorityQueue<Task>();
        private static boolean started;
        private World genWorld; private OverworldChunkGenerator gen; private BiomeSource source;

        static void add(Task t) {
            synchronized (QUEUE) {
                if (!started) {
                    started = true;
                    for (int i = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1)); i > 0; i--) {
                        Workers w = new Workers(); w.setName("Granite chunks " + i); w.setDaemon(true); w.start();
                    }
                }
                QUEUE.add(t); QUEUE.notify();
            }
        }

        @Override public void run() {
            while (true) {
                Task t;
                synchronized (QUEUE) {
                    while ((t = QUEUE.poll()) == null) try { QUEUE.wait(); } catch (InterruptedException ignored) { }
                }
                if (!t.start()) continue;
                int end = FAILED;  // on any problem the server thread does it the original way
                try {
                    t.nbt = t.ahead.storage.granite$read(t.x, t.z);
                    if (t.nbt == null && t.ahead.terrain) {
                        OverworldChunkGenerator g = generator(t.ahead.world); ProtoChunk blocks = new ProtoChunk();
                        g.buildTerrain(t.x, t.z, blocks);
                        t.biomes = source.getBiomes(null, t.x * 16, t.z * 16, 16, 16); t.blocks = blocks;
                    }
                    end = DONE;
                } catch (Throwable ignored) { } finally { t.end(end); }
            }
        }

        private OverworldChunkGenerator generator(World w) {
            if (genWorld != w) {
                gen = new OverworldChunkGenerator(w, w.getSeed(), false, w.getData().getGeneratorOptions());
                source = new BiomeSource(w.getData());
                ((Terrain) (Object) gen).granite$worker(source); genWorld = w;
            }
            return gen;
        }
    }
}
