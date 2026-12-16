package dev.granite.core;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Tiny properties config, loaded before mixins apply. */
public final class GraniteConfig {
    public static final boolean FAST_CHUNK_SEND;
    public static final boolean STRUCTURE_RING_CACHE;
    public static final boolean FAST_VILLAGER_LOAD;
    public static final boolean SKIP_UNCHANGED_SAVES;
    public static final boolean BATCH_FORCELOAD;
    public static final float INITIAL_CHUNKS_PER_TICK;

    static {
        Path file = Path.of("config", "granite-core.properties");
        Properties p = new Properties();
        p.setProperty("fast-initial-chunk-send", "true");
        p.setProperty("structure-ring-cache", "true");
        p.setProperty("fast-villager-load", "true");
        p.setProperty("skip-unchanged-chunk-saves", "true");
        p.setProperty("initial-chunks-per-tick", "24");
        p.setProperty("batch-forceload", "true");
        boolean missing = true;
        if (Files.exists(file)) {
            Properties user = new Properties();
            try (Reader r = Files.newBufferedReader(file)) { user.load(r); } catch (IOException ignored) { }
            missing = !user.keySet().containsAll(p.keySet());
            p.putAll(user);
        }
        if (missing) {
            try {
                Files.createDirectories(file.getParent());
                try (Writer w = Files.newBufferedWriter(file)) {
                    p.store(w, "Granite Core settings. Restart the server after changing.\n"
                        + "structure-ring-cache: saves stronghold positions so they aren't recomputed on every start (stored in .granite/cache).\n"
                        + "fast-villager-load: skips a villager AI brain that vanilla builds and immediately discards when loading from disk.\n"
                        + "skip-unchanged-chunk-saves: don't rewrite chunks that were loaded but never changed (vanilla rewrites every loaded chunk).\n"
                        + "batch-forceload: /forceload add loads all its chunks in parallel instead of one by one (still all loaded when it returns).\n"
                        + "initial-chunks-per-tick: how fast chunks are sent to a player before their client reports its own rate (vanilla 9, max 64).");
                }
            } catch (IOException ignored) { }
        }
        FAST_CHUNK_SEND = Boolean.parseBoolean(p.getProperty("fast-initial-chunk-send").trim());
        STRUCTURE_RING_CACHE = Boolean.parseBoolean(p.getProperty("structure-ring-cache", "true").trim());
        SKIP_UNCHANGED_SAVES = Boolean.parseBoolean(p.getProperty("skip-unchanged-chunk-saves", "true").trim());
        FAST_VILLAGER_LOAD = Boolean.parseBoolean(p.getProperty("fast-villager-load", "true").trim());
        BATCH_FORCELOAD = Boolean.parseBoolean(p.getProperty("batch-forceload", "true").trim());
        INITIAL_CHUNKS_PER_TICK = clamp(parseInt(p.getProperty("initial-chunks-per-tick"), 24), 1, 64);
    }

    private static int parseInt(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
    }
    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    private GraniteConfig() { }
}
