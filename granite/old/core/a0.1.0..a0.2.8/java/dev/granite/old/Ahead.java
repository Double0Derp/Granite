package dev.granite.old;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.block.Block;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;

/**
 * Prepares chunks the server thread is about to need: reads and unpacks the chunk file, or, without one, builds the bare
 * terrain with a generator of its own. Terrain depends on nothing but the seed and the position. Everything that touches the
 * world (light, decoration, entities) stays on the server thread and in the game's order. All methods are for the server thread.
 */
public final class Ahead {
    private static final int LIMIT = 1024;

    private static final class Job {
        static final int WAITING = 0, RUNNING = 1, DONE = 2, DROPPED = 3;
        final int x, z;
        final AtomicInteger state = new AtomicInteger();
        volatile Object result; // NbtCompound, WorldChunk or null after a failure
        Job(int x, int z) { this.x = x; this.z = z; }
    }

    private final World world;
    private final long seed;
    private final File dir;
    private final boolean terrain, files;
    private final LinkedHashMap<Long, Job> jobs = new LinkedHashMap<>();
    private final ArrayDeque<Job> queue = new ArrayDeque<>();
    private boolean started;

    public Ahead(World world, File dir, boolean terrain, boolean files) {
        this.world = world; this.seed = world.seed; this.dir = dir; this.terrain = terrain; this.files = files;
        Block.STONE.getClass(); // the block table must not be set up by two threads at once
    }

    private static Long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    /** Only for chunks that are not loaded: their file cannot change until they are. */
    public void request(int x, int z) {
        Long k = key(x, z);
        if (jobs.containsKey(k)) return;
        Job j = new Job(x, z);
        jobs.put(k, j);
        if (jobs.size() > LIMIT) {
            Iterator<Map.Entry<Long, Job>> it = jobs.entrySet().iterator();
            Job old = it.next().getValue(); it.remove();
            old.state.compareAndSet(Job.WAITING, Job.DROPPED);
        }
        synchronized (queue) { queue.add(j); queue.notify(); }
        if (!started) start();
    }

    private Object take(int x, int z, boolean remove) {
        Job j = remove ? jobs.remove(key(x, z)) : jobs.get(key(x, z));
        if (j == null) return null;
        // not begun yet: the server thread does it itself, which is quicker than waiting
        if (j.state.compareAndSet(Job.WAITING, Job.DROPPED)) return null;
        if (j.state.get() == Job.RUNNING) synchronized (j) {
            boolean interrupted = false;
            while (j.state.get() == Job.RUNNING) try { j.wait(); } catch (InterruptedException e) { interrupted = true; }
            if (interrupted) Thread.currentThread().interrupt();
        }
        return j.result;
    }

    /** The unpacked chunk file, or null when it has to be read now. */
    public NbtCompound file(int x, int z) {
        Object r = take(x, z, false);
        return r instanceof NbtCompound ? (NbtCompound) r : null;
    }

    /** Bare terrain without height map and light, or null when it has to be made now. */
    public WorldChunk terrain(int x, int z) {
        Object r = take(x, z, true);
        return r instanceof WorldChunk ? (WorldChunk) r : null;
    }

    /** The chunk is loaded or was written: nothing prepared for it may be used later. */
    public void forget(int x, int z) {
        Job j = jobs.remove(key(x, z));
        if (j != null) j.state.compareAndSet(Job.WAITING, Job.DROPPED);
    }

    private void start() {
        started = true;
        int n = Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() - 1));
        for (int i = 0; i < n; i++) {
            Thread t = new Thread(this::work, "Granite chunk worker " + (i + 1));
            t.setDaemon(true); t.setPriority(Thread.NORM_PRIORITY - 1); t.start();
        }
    }

    private void work() {
        OverworldChunkGenerator generator = null;
        while (true) {
            Job j;
            synchronized (queue) {
                while ((j = queue.poll()) == null) try { queue.wait(); } catch (InterruptedException e) { return; }
            }
            if (!j.state.compareAndSet(Job.WAITING, Job.RUNNING)) continue;
            Object r = null;
            try {
                File f = new File(new File(new File(dir, Integer.toString(j.x & 63, 36)), Integer.toString(j.z & 63, 36)),
                    "c." + Integer.toString(j.x, 36) + "." + Integer.toString(j.z, 36) + ".dat");
                if (f.exists()) {
                    if (files) try (FileInputStream in = new FileInputStream(f)) { r = NbtIo.readCompressed(in); }
                } else if (terrain) {
                    if (generator == null) ((Worker) (generator = new OverworldChunkGenerator(world, seed))).granite$worker();
                    r = generator.getChunk(j.x, j.z);
                }
            } catch (Throwable e) {
                r = null; // the server thread does it again and reports what is wrong
                generator = null;
            }
            synchronized (j) { j.result = r; j.state.set(Job.DONE); j.notifyAll(); }
        }
    }

    /** A generator that belongs to one worker thread. */
    public interface Worker { void granite$worker(); boolean granite$isWorker(); }

    /** The server's chunk cache. */
    public interface Cache {
        /** Prepares the square of chunks around a position, row by row like the game asks for them. */
        void granite$prepare(int x, int z, int radius);
        /** The loaded chunk or null. Never loads one. */
        WorldChunk granite$get(int x, int z);
    }

    /** The chunk storage. */
    public interface Storage { File granite$dir(); void granite$ahead(Ahead ahead); }

    /** The world field of the chunk cache, whose type changed in a0.1.2_01. */
    public interface Owned { World granite$world(); }
}
