package dev.granite.old.ahead;

import dev.granite.old.ChunkLookup;
import dev.granite.old.Options;
import java.io.File;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.chunk.ServerChunkCache;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.storage.ChunkStorage;
import net.minecraft.world.chunk.storage.RegionChunkStorage;
import net.minecraft.world.chunk.storage.RegionIo;
import dev.granite.old.mixin.RegionChunkStorageAccess;

/**
 * Generates the bare terrain of chunks the game is about to ask for on other threads. The main thread still decorates and lights
 * every chunk itself, in the game's own order, and only takes the prepared terrain when it gets to it. Anything missing or failed
 * here is simply done the original way. (Reading saved chunks ahead was tried too: it made a restart slower, not faster.)
 */
public final class Ahead {
    private static final int MAX = 64; // prepared or in work per world; a new chunk takes about 100 KB
    private static final ThreadPoolExecutor POOL;
    static {
        int n = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
        POOL = new ThreadPoolExecutor(n, n, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(), new ThreadFactory() {
            private int count;
            @Override public synchronized Thread newThread(Runnable r) { return new Worker(r, "Granite chunk worker " + ++count); }
        });
        POOL.allowCoreThreadTimeOut(true);
    }
    /** Game code that would touch shared state asks for this type first. */
    public static final class Worker extends Thread {
        Worker(Runnable r, String name) { super(r, name); this.setDaemon(true); this.setPriority(NORM_PRIORITY - 1); }
    }

    private final class Task implements Runnable {
        final int x, z; final AtomicBoolean taken = new AtomicBoolean(); final long made = System.nanoTime();
        final FutureTask<Object> done = new FutureTask<Object>(this, null);
        WorldChunk terrain; Object extra; long random;
        Task(int x, int z) { this.x = x; this.z = z; }
        @Override public void run() {
            if (!this.taken.compareAndSet(false, true)) return;
            try {
                ChunkSource g = spare.poll();
                if (g == null) g = generator.granite$copy();
                WorldChunk c = g.getChunk(this.x, this.z);
                Random r = ((Terrain) g).granite$random();
                if (r instanceof SeedRandom) { this.random = ((SeedRandom) r).state(); this.extra = ((Terrain) g).granite$extra(this.x, this.z); this.terrain = c; spare.add(g); }
            } catch (Throwable t) { this.terrain = null; } // the main thread does it again and reports what is wrong
        }
    }

    private final ServerChunkCache cache;
    private final File dir;
    private final Terrain generator; // the game's own
    private final ConcurrentLinkedQueue<ChunkSource> spare = new ConcurrentLinkedQueue<ChunkSource>();
    private final LinkedHashMap<Long, Task> tasks = new LinkedHashMap<Long, Task>();
    private final ArrayDeque<Long> wanted = new ArrayDeque<Long>();

    private Ahead(ServerChunkCache cache, File dir, Terrain generator) {
        this.cache = cache; this.dir = dir; this.generator = generator;
    }

    public static Ahead create(ServerChunkCache cache, ChunkStorage storage, ChunkSource generator) {
        if (!Options.on("terrainAhead") || !(generator instanceof Terrain) || storage == null || storage.getClass() != RegionChunkStorage.class) return null;
        return new Ahead(cache, ((RegionChunkStorageAccess) storage).granite$dir(), (Terrain) generator);
    }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    /** Main thread: this chunk will be asked for soon. */
    public static void hint(ServerChunkCache cache, int x, int z) {
        Ahead a = ((ChunkLookup) cache).granite$ahead();
        if (a == null) return;
        if (a.tasks.size() >= MAX) a.dropOld();
        if (a.tasks.size() < MAX && a.wanted.isEmpty()) a.start(x, z);
        else if (a.wanted.size() < 1024) a.wanted.add(key(x, z));
    }

    private void start(int x, int z) {
        Long k = key(x, z);
        if (this.tasks.containsKey(k) || this.cache.hasChunk(x, z) || this.saved(x, z)) return;
        Task t = new Task(x, z); this.tasks.put(k, t); POOL.execute(t.done);
    }

    /** A chunk that nobody came for within ten seconds makes room. */
    private void dropOld() {
        long now = System.nanoTime();
        for (Iterator<Task> i = this.tasks.values().iterator(); i.hasNext(); ) {
            Task t = i.next();
            if (now - t.made < 10000000000L) break;
            t.taken.set(true); i.remove();
        }
    }

    private boolean saved(int x, int z) {
        // Asking RegionIo first would create the file for a chunk that may never be loaded.
        return new File(this.dir, "region/r." + (x >> 5) + "." + (z >> 5) + ".mcr").exists() && RegionIo.getRegionFile(this.dir, x, z).hasChunkData(x & 31, z & 31);
    }

    /** Main thread, for a chunk that isn't saved anywhere: its terrain, or null if the game has to generate it. */
    public WorldChunk terrain(ChunkSource generator, int x, int z) {
        Task t = this.tasks.remove(key(x, z));
        while (this.tasks.size() < MAX && !this.wanted.isEmpty()) { long k = this.wanted.poll(); this.start((int) (k >> 32), (int) k); }
        // Not begun yet: quicker to do it here than to wait for it.
        if (t == null || t.taken.compareAndSet(false, true)) return null;
        try { t.done.get(); } catch (Exception e) { return null; }
        if (t.terrain == null || generator != this.generator || !this.generator.granite$ready()) return null;
        // The Nether decorates with whatever its random was left at, so the game's generator continues from the copy's.
        Random r = this.generator.granite$random();
        if (!(r instanceof SeedRandom)) return null;
        ((SeedRandom) r).state(t.random);
        this.generator.granite$finish(t.terrain, t.extra);
        return t.terrain;
    }

    /** The square around a player, in the order ChunkMap.addPlayer loads it. */
    public static void around(Entity player, int distance) {
        if (!(player.world instanceof ServerWorld)) return;
        ServerChunkCache cache = ((ServerWorld) player.world).chunkCache;
        int cx = (int) player.x >> 4, cz = (int) player.z >> 4, x = 0, z = 0, turn = 0;
        int[][] steps = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
        hint(cache, cx, cz);
        for (int side = 1; side <= distance * 2 + 1; side++) for (int k = side > distance * 2 ? 1 : 0; k < 2; k++, turn++)
            for (int i = 0; i < Math.min(side, distance * 2); i++) { x += steps[turn & 3][0]; z += steps[turn & 3][1]; hint(cache, cx + x, cz + z); }
    }

    /** The new edge when a player moves on, and one more row in the same direction. */
    public static void moved(Entity player, double fromX, double fromZ, int distance) {
        double dx = fromX - player.x, dz = fromZ - player.z;
        if (dx * dx + dz * dz < 64 || !(player.world instanceof ServerWorld)) return;
        int cx = (int) player.x >> 4, cz = (int) player.z >> 4, ox = (int) fromX >> 4, oz = (int) fromZ >> 4;
        if (cx == ox && cz == oz) return;
        ServerChunkCache cache = ((ServerWorld) player.world).chunkCache;
        edge(cache, cx, cz, ox, oz, distance);
        edge(cache, cx + Integer.signum(cx - ox), cz + Integer.signum(cz - oz), cx, cz, distance);
    }

    private static void edge(ServerChunkCache cache, int cx, int cz, int ox, int oz, int d) {
        for (int x = cx - d; x <= cx + d; x++) for (int z = cz - d; z <= cz + d; z++)
            if (Math.abs(x - ox) > d || Math.abs(z - oz) > d) hint(cache, x, z);
    }
}
