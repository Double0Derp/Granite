package dev.granite.old;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.storage.ChunkStorage;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;

/**
 * Reads saved chunks, or computes the terrain of new ones, on other threads shortly before the server thread needs them.
 * The server thread still adds, decorates and lights every chunk itself, in the game's order, so the world is the same.
 */
public final class ChunkAhead {
    private static final int THREADS = Math.min(3, Runtime.getRuntime().availableProcessors() - 1);

    /** The job of the chunk being loaded right now, or null. Server thread only. */
    public static Job current;

    public static final class Job {
        final int x, z;
        final Callable<NbtCompound> reader;
        final AtomicBoolean taken = new AtomicBoolean();
        final CountDownLatch done = new CountDownLatch(1);
        /** what was on disk, or null */
        public NbtCompound saved;
        /** blocks of a new chunk, or null */
        public byte[] terrain;

        public boolean isFor(int cx, int cz) { return x == cx && z == cz; }

        Job(int x, int z, Callable<NbtCompound> reader) { this.x = x; this.z = z; this.reader = reader; }
    }

    private final World world;
    private final ChunkReader storage;
    private final Map<Long, Job> jobs = new HashMap<>(); // server thread only
    private final LinkedBlockingQueue<Job> queue = new LinkedBlockingQueue<>();
    private final ThreadLocal<Terrain> generators = new ThreadLocal<>();

    /** null if this world can't be loaded ahead, or if there is only one processor */
    public static ChunkAhead create(World world, ChunkStorage storage, ChunkSource generator) {
        if (!Options.on("load-chunks-ahead") || THREADS < 1) return null;
        if (!(storage instanceof ChunkReader) || generator == null || generator.getClass() != OverworldChunkGenerator.class) return null;
        if (world.getBiomeSource() == null || world.getBiomeSource().getClass() != BiomeSource.class) return null;
        return new ChunkAhead(world, (ChunkReader) storage);
    }

    private ChunkAhead(World world, ChunkReader storage) {
        this.world = world; this.storage = storage;
        // these classes need each other while they load: two threads starting that at once could block for ever
        if (Block.STONE == null || Item.BY_ID == null || Biome.FOREST == null) throw new IllegalStateException();
        for (int i = 0; i < THREADS; i++) {
            Thread t = new Thread(this::work, "Granite chunk loader " + (i + 1));
            t.setDaemon(true); t.start();
        }
    }

    private void work() {
        try {
            while (true) run(queue.take());
        } catch (InterruptedException e) { /* the server is gone */ }
    }

    private void run(Job job) {
        if (!job.taken.compareAndSet(false, true)) return;
        try {
            job.saved = job.reader.call();
            if (job.saved == null) {
                Terrain g = generators.get();
                if (g == null) {
                    g = (Terrain) world.dimension.createChunkGenerator();
                    g.granite$setBiomes(new BiomeSource(world));
                    generators.set(g);
                }
                job.terrain = g.granite$terrain(job.x, job.z);
            }
        } catch (Throwable e) {
            // the server thread does the job again the normal way and reports what is wrong
            job.saved = null; job.terrain = null;
        } finally {
            job.done.countDown();
        }
    }

    /** Asks for a chunk that is not loaded and that the server thread will load before it saves or unloads anything. */
    public void request(int x, int z) {
        Long key = ChunkKey.of(x, z);
        if (jobs.containsKey(key)) return;
        Job job = new Job(x, z, storage.granite$reader(x, z));
        jobs.put(key, job); queue.add(job);
    }

    /** The finished job for a chunk; null if nobody started it. While another thread is at it, this one does the next job. */
    public Job take(int x, int z) {
        if (jobs.isEmpty()) return null;
        Job job = jobs.remove(ChunkKey.of(x, z));
        if (job == null || job.x != x || job.z != z || job.taken.compareAndSet(false, true)) return null;
        while (job.done.getCount() > 0) {
            Job next = queue.poll();
            if (next != null) { run(next); continue; }
            try { job.done.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return null; }
        }
        return job;
    }

    /** Drops what was asked for but not used: it could be out of date later. */
    public void clear() {
        queue.clear(); jobs.clear();
    }
}
