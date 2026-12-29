package dev.granite.core;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;

/**
 * Vanilla's /forceload add loads each chunk synchronously right after adding its ticket, so a large
 * area loads one chunk at a time. Granite adds every ticket first and then waits for all of them, so the
 * chunks load in parallel. As in vanilla, every chunk is loaded when the command returns.
 */
public final class ForceLoadBatch {
    public static final class Pending {
        public final ServerLevel level;
        public final int x, z;
        public Pending(ServerLevel level, int x, int z) { this.level = level; this.x = x; this.z = z; }
    }

    private static final ThreadLocal<List<Pending>> BATCH = new ThreadLocal<>();

    public static List<Pending> current() { return BATCH.get(); }

    public static List<Pending> begin() {
        List<Pending> list = new ArrayList<>();
        BATCH.set(list);
        return list;
    }

    public static void end() { BATCH.remove(); }
}
