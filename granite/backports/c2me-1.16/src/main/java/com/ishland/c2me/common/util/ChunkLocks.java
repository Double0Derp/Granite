package com.ishland.c2me.common.util;

import com.ishland.c2me.common.GlobalExecutors;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.util.math.ChunkPos;

/**
 * Locks for sets of chunks (Granite; replaces AsyncCombinedLock, which took the locks one by one, backed off and tried again, and
 * could lose a request that way: the chunk was then never made and the server hung). A request gets all of its chunks in one step, or
 * waits at one chunk that is taken and is looked at again when that chunk is released. No request holds a part of its chunks while it
 * waits, so there are no deadlocks, and nothing has to be retried on another thread.
 */
public final class ChunkLocks {
    private static final class Request {
        final Set<ChunkPos> chunks;
        final CompletableFuture<Runnable> granted = new CompletableFuture<>();

        Request(Set<ChunkPos> chunks) { this.chunks = chunks; }
    }

    private final Set<ChunkPos> taken = new HashSet<>();
    private final Map<ChunkPos, ArrayDeque<Request>> waiting = new HashMap<>();

    /** Completes with the action that gives the chunks back; it has to be run exactly once. */
    public CompletableFuture<Runnable> acquire(Collection<ChunkPos> chunks) {
        final Request request = new Request(new HashSet<>(chunks));
        final boolean now;
        synchronized (this) {
            now = this.takeOrWait(request);
        }
        if (now) this.grant(request);
        return request.granted;
    }

    /** Runs the task with the chunks locked until its future is done, however it ends. */
    public <T> CompletableFuture<T> with(Collection<ChunkPos> chunks, Supplier<CompletableFuture<T>> task) {
        return this.acquire(chunks).thenCompose(release -> {
            final CompletableFuture<T> future;
            try {
                future = task.get();
            } catch (Throwable t) {
                release.run();
                throw t;
            }
            return future.whenComplete((result, throwable) -> release.run());
        });
    }

    private boolean takeOrWait(Request request) {
        for (ChunkPos pos : request.chunks) {
            if (this.taken.contains(pos)) {
                this.waiting.computeIfAbsent(pos, unused -> new ArrayDeque<>()).add(request);
                return false;
            }
        }
        this.taken.addAll(request.chunks);
        return true;
    }

    private void grant(Request request) {
        request.granted.complete(() -> this.release(request));
    }

    private void release(Request request) {
        final List<Request> next = new ArrayList<>();
        synchronized (this) {
            this.taken.removeAll(request.chunks);
            for (ChunkPos pos : request.chunks) {
                final ArrayDeque<Request> queue = this.waiting.remove(pos);
                if (queue == null) continue;
                for (Request waiter : queue) {
                    if (this.takeOrWait(waiter)) next.add(waiter);
                }
            }
        }
        // Outside the lock, because this starts whatever was waiting; on the workers, so that long chains don't pile up on one stack.
        next.forEach(waiter -> GlobalExecutors.reporting.execute(() -> this.grant(waiter)));
    }
}
