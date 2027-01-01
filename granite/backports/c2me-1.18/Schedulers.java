package com.ishland.c2me.base.common.scheduler;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One scheduler per dimension, as C2ME itself does from Minecraft 1.19.4 on. Added by Granite. */
public final class Schedulers {
    private static final Map<Object, SchedulerThread> ALL = new ConcurrentHashMap<>();

    /** @param chunkLock the dimension's chunk lock: there is exactly one for each */
    public static SchedulerThread of(Object chunkLock) {
        return ALL.computeIfAbsent(chunkLock, k -> {
            SchedulerThread[] made = new SchedulerThread[1];
            // Started from a daemon thread, the scheduler is one too and doesn't keep a stopped server alive.
            Thread t = new Thread(() -> made[0] = new SchedulerThread(), "C2ME scheduler starter");
            t.setDaemon(true);
            t.start();
            boolean interrupted = false;
            while (true) {
                try { t.join(); break; } catch (InterruptedException e) { interrupted = true; }
            }
            if (interrupted) Thread.currentThread().interrupt();
            return made[0];
        });
    }

    private Schedulers() { }
}
