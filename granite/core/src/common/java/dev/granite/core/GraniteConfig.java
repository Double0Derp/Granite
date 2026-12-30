package dev.granite.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * config/granite-core.properties, read before mixins apply. Every version's jar holds a different set of
 * optimizations, so the file lists only the switches whose mixins are inside this jar.
 */
public final class GraniteConfig {
    private static final class Option {
        final String key, help;
        final String[] mixins;
        Option(String key, String help, String... mixins) { this.key = key; this.help = help; this.mixins = mixins; }
    }

    private static final Option[] OPTIONS = {
        new Option("batch-forceload", "/forceload add loads all its chunks in parallel instead of one by one (still all loaded when it returns).",
            "ForceLoadCommandMixin", "ServerLevelForceMixin"),
        new Option("fast-initial-chunk-send", "send chunks to a new player faster until their client reports its own rate.",
            "PlayerChunkSenderMixin"),
        new Option("structure-ring-cache", "saves stronghold positions so they aren't recomputed on every start (stored in .granite/cache).",
            "ChunkGeneratorStructureStateMixin", "StrongholdCacheMixin"),
        new Option("fast-villager-load", "builds a loaded villager's AI once instead of several times. The villager ends up the same.",
            "EntityTypeMixin", "LivingEntityMixin", "VillagerMixin"),
        new Option("skip-unchanged-chunk-saves", "don't rewrite chunks that were loaded but never changed (vanilla rewrites every loaded chunk).",
            "SimpleRegionStorageMixin", "SerializableChunkDataMixin", "ChunkStorageMixin", "ChunkSerializerMixin"),
        new Option("rust-terrain", "generates the terrain's shape with Granite's Rust library. Off: Java does it. The terrain is the same.",
            "RustTerrainMixin", "RustRandomStateMixin"),
        new Option("rust-biomes", "looks up biomes with Granite's Rust library. The biomes are the same.", "RustBiomeMixin"),
    };

    private static final Map<String, Boolean> BY_MIXIN = new LinkedHashMap<>();
    private static final Properties VALUES = new Properties();
    public static final float INITIAL_CHUNKS_PER_TICK;

    static {
        Path file = Paths.get("config", "granite-core.properties");
        Properties defaults = new Properties();
        StringBuilder help = new StringBuilder("Granite Core settings. Restart the server after changing.");
        for (Option o : OPTIONS) {
            if (!present(o.mixins)) continue;
            defaults.setProperty(o.key, "true");
            help.append('\n').append(o.key).append(": ").append(o.help);
        }
        if (defaults.containsKey("fast-initial-chunk-send")) {
            defaults.setProperty("initial-chunks-per-tick", "24");
            help.append("\ninitial-chunks-per-tick: the rate for fast-initial-chunk-send (vanilla 9, max 64).");
        }
        VALUES.putAll(defaults);
        boolean missing = true;
        if (Files.exists(file)) {
            Properties user = new Properties();
            try (Reader r = Files.newBufferedReader(file)) { user.load(r); } catch (IOException ignored) { }
            missing = !user.keySet().containsAll(defaults.keySet());
            VALUES.putAll(user);
        }
        if (missing) {
            try {
                Files.createDirectories(file.getParent());
                try (Writer w = Files.newBufferedWriter(file)) { VALUES.store(w, help.toString()); }
            } catch (IOException ignored) { }
        }
        for (Option o : OPTIONS) for (String m : o.mixins) BY_MIXIN.put(m, enabled(o.key));
        int rate = 24;
        try { rate = Integer.parseInt(VALUES.getProperty("initial-chunks-per-tick", "24").trim()); } catch (NumberFormatException ignored) { }
        INITIAL_CHUNKS_PER_TICK = Math.max(1, Math.min(64, rate));
    }

    public static boolean enabled(String key) { return Boolean.parseBoolean(VALUES.getProperty(key, "true").trim()); }

    /** Whether a mixin (by simple name) is switched on. Mixins no option mentions always are. */
    static boolean mixinEnabled(String name) {
        Boolean b = BY_MIXIN.get(name);
        return b == null || b;
    }

    private static boolean present(String[] mixins) {
        for (String m : mixins) {
            try (InputStream in = GraniteConfig.class.getResourceAsStream("/dev/granite/core/mixin/" + m + ".class")) {
                if (in != null) return true;
            } catch (IOException ignored) { }
        }
        return false;
    }

    private GraniteConfig() { }
}
