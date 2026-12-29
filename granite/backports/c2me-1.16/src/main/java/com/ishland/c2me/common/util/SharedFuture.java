package com.ishland.c2me.common.util;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A future that many threads can follow (Granite). In Java 8, CompletableFuture.cleanStack relinks a follower that another thread has
 * just taken off the list, which can cut off the followers behind it: they never run, and the server hangs waiting for a chunk. Java 9
 * repaired it. Here every follower gets a future of its own, so that no list that Java keeps ever holds more than one.
 */
public final class SharedFuture<T> extends CompletableFuture<T> {
    private static final boolean NEEDED = System.getProperty("java.specification.version", "").startsWith("1.");

    private List<CompletableFuture<T>> followers = new ArrayList<>(); // null: done

    private SharedFuture() {
    }

    /** The same result as the given future, which nothing else may follow. On Java 9 and later, that future itself. */
    public static <T> CompletableFuture<T> of(CompletableFuture<T> source) {
        if (!NEEDED || source.isDone() || source instanceof SharedFuture) return source;
        final SharedFuture<T> shared = new SharedFuture<>();
        source.whenComplete((value, error) -> {
            if (error == null) shared.complete(value);
            else shared.completeExceptionally(error);
        });
        return shared;
    }

    @Override
    public CompletableFuture<T> toCompletableFuture() {
        final CompletableFuture<T> follower = new CompletableFuture<>();
        synchronized (this) {
            if (this.followers != null) {
                this.followers.add(follower);
                return follower;
            }
        }
        this.pass(follower);
        return follower;
    }

    private void pass(CompletableFuture<T> follower) {
        super.whenComplete((value, error) -> { // done already, so this runs at once
            if (error == null) follower.complete(value);
            else follower.completeExceptionally(error);
        });
    }

    private void done() {
        final List<CompletableFuture<T>> waiting;
        synchronized (this) {
            waiting = this.followers;
            this.followers = null;
        }
        if (waiting != null) waiting.forEach(this::pass);
    }

    @Override
    public boolean complete(T value) {
        final boolean first = super.complete(value);
        this.done();
        return first;
    }

    @Override
    public boolean completeExceptionally(Throwable error) {
        final boolean first = super.completeExceptionally(error);
        this.done();
        return first;
    }

    @Override
    public boolean cancel(boolean mayInterruptIfRunning) {
        final boolean cancelled = super.cancel(mayInterruptIfRunning);
        this.done();
        return cancelled;
    }

    @Override
    public <U> CompletableFuture<U> thenApply(Function<? super T, ? extends U> fn) {
        return this.toCompletableFuture().thenApply(fn);
    }

    @Override
    public <U> CompletableFuture<U> thenApplyAsync(Function<? super T, ? extends U> fn) {
        return this.toCompletableFuture().thenApplyAsync(fn);
    }

    @Override
    public <U> CompletableFuture<U> thenApplyAsync(Function<? super T, ? extends U> fn, Executor executor) {
        return this.toCompletableFuture().thenApplyAsync(fn, executor);
    }

    @Override
    public CompletableFuture<Void> thenAccept(Consumer<? super T> fn) {
        return this.toCompletableFuture().thenAccept(fn);
    }

    @Override
    public CompletableFuture<Void> thenAcceptAsync(Consumer<? super T> fn) {
        return this.toCompletableFuture().thenAcceptAsync(fn);
    }

    @Override
    public CompletableFuture<Void> thenAcceptAsync(Consumer<? super T> fn, Executor executor) {
        return this.toCompletableFuture().thenAcceptAsync(fn, executor);
    }

    @Override
    public CompletableFuture<Void> thenRun(Runnable fn) {
        return this.toCompletableFuture().thenRun(fn);
    }

    @Override
    public CompletableFuture<Void> thenRunAsync(Runnable fn) {
        return this.toCompletableFuture().thenRunAsync(fn);
    }

    @Override
    public CompletableFuture<Void> thenRunAsync(Runnable fn, Executor executor) {
        return this.toCompletableFuture().thenRunAsync(fn, executor);
    }

    @Override
    public <U, V> CompletableFuture<V> thenCombine(CompletionStage<? extends U> other, BiFunction<? super T, ? super U, ? extends V> fn) {
        return this.toCompletableFuture().thenCombine(other, fn);
    }

    @Override
    public <U, V> CompletableFuture<V> thenCombineAsync(CompletionStage<? extends U> other, BiFunction<? super T, ? super U, ? extends V> fn) {
        return this.toCompletableFuture().thenCombineAsync(other, fn);
    }

    @Override
    public <U, V> CompletableFuture<V> thenCombineAsync(CompletionStage<? extends U> other, BiFunction<? super T, ? super U, ? extends V> fn, Executor executor) {
        return this.toCompletableFuture().thenCombineAsync(other, fn, executor);
    }

    @Override
    public <U> CompletableFuture<Void> thenAcceptBoth(CompletionStage<? extends U> other, BiConsumer<? super T, ? super U> fn) {
        return this.toCompletableFuture().thenAcceptBoth(other, fn);
    }

    @Override
    public <U> CompletableFuture<Void> thenAcceptBothAsync(CompletionStage<? extends U> other, BiConsumer<? super T, ? super U> fn) {
        return this.toCompletableFuture().thenAcceptBothAsync(other, fn);
    }

    @Override
    public <U> CompletableFuture<Void> thenAcceptBothAsync(CompletionStage<? extends U> other, BiConsumer<? super T, ? super U> fn, Executor executor) {
        return this.toCompletableFuture().thenAcceptBothAsync(other, fn, executor);
    }

    @Override
    public CompletableFuture<Void> runAfterBoth(CompletionStage<?> other, Runnable fn) {
        return this.toCompletableFuture().runAfterBoth(other, fn);
    }

    @Override
    public CompletableFuture<Void> runAfterBothAsync(CompletionStage<?> other, Runnable fn) {
        return this.toCompletableFuture().runAfterBothAsync(other, fn);
    }

    @Override
    public CompletableFuture<Void> runAfterBothAsync(CompletionStage<?> other, Runnable fn, Executor executor) {
        return this.toCompletableFuture().runAfterBothAsync(other, fn, executor);
    }

    @Override
    public <U> CompletableFuture<U> applyToEither(CompletionStage<? extends T> other, Function<? super T, U> fn) {
        return this.toCompletableFuture().applyToEither(other, fn);
    }

    @Override
    public <U> CompletableFuture<U> applyToEitherAsync(CompletionStage<? extends T> other, Function<? super T, U> fn) {
        return this.toCompletableFuture().applyToEitherAsync(other, fn);
    }

    @Override
    public <U> CompletableFuture<U> applyToEitherAsync(CompletionStage<? extends T> other, Function<? super T, U> fn, Executor executor) {
        return this.toCompletableFuture().applyToEitherAsync(other, fn, executor);
    }

    @Override
    public CompletableFuture<Void> acceptEither(CompletionStage<? extends T> other, Consumer<? super T> fn) {
        return this.toCompletableFuture().acceptEither(other, fn);
    }

    @Override
    public CompletableFuture<Void> acceptEitherAsync(CompletionStage<? extends T> other, Consumer<? super T> fn) {
        return this.toCompletableFuture().acceptEitherAsync(other, fn);
    }

    @Override
    public CompletableFuture<Void> acceptEitherAsync(CompletionStage<? extends T> other, Consumer<? super T> fn, Executor executor) {
        return this.toCompletableFuture().acceptEitherAsync(other, fn, executor);
    }

    @Override
    public CompletableFuture<Void> runAfterEither(CompletionStage<?> other, Runnable fn) {
        return this.toCompletableFuture().runAfterEither(other, fn);
    }

    @Override
    public CompletableFuture<Void> runAfterEitherAsync(CompletionStage<?> other, Runnable fn) {
        return this.toCompletableFuture().runAfterEitherAsync(other, fn);
    }

    @Override
    public CompletableFuture<Void> runAfterEitherAsync(CompletionStage<?> other, Runnable fn, Executor executor) {
        return this.toCompletableFuture().runAfterEitherAsync(other, fn, executor);
    }

    @Override
    public <U> CompletableFuture<U> thenCompose(Function<? super T, ? extends CompletionStage<U>> fn) {
        return this.toCompletableFuture().thenCompose(fn);
    }

    @Override
    public <U> CompletableFuture<U> thenComposeAsync(Function<? super T, ? extends CompletionStage<U>> fn) {
        return this.toCompletableFuture().thenComposeAsync(fn);
    }

    @Override
    public <U> CompletableFuture<U> thenComposeAsync(Function<? super T, ? extends CompletionStage<U>> fn, Executor executor) {
        return this.toCompletableFuture().thenComposeAsync(fn, executor);
    }

    @Override
    public CompletableFuture<T> whenComplete(BiConsumer<? super T, ? super Throwable> fn) {
        return this.toCompletableFuture().whenComplete(fn);
    }

    @Override
    public CompletableFuture<T> whenCompleteAsync(BiConsumer<? super T, ? super Throwable> fn) {
        return this.toCompletableFuture().whenCompleteAsync(fn);
    }

    @Override
    public CompletableFuture<T> whenCompleteAsync(BiConsumer<? super T, ? super Throwable> fn, Executor executor) {
        return this.toCompletableFuture().whenCompleteAsync(fn, executor);
    }

    @Override
    public <U> CompletableFuture<U> handle(BiFunction<? super T, Throwable, ? extends U> fn) {
        return this.toCompletableFuture().handle(fn);
    }

    @Override
    public <U> CompletableFuture<U> handleAsync(BiFunction<? super T, Throwable, ? extends U> fn) {
        return this.toCompletableFuture().handleAsync(fn);
    }

    @Override
    public <U> CompletableFuture<U> handleAsync(BiFunction<? super T, Throwable, ? extends U> fn, Executor executor) {
        return this.toCompletableFuture().handleAsync(fn, executor);
    }

    @Override
    public CompletableFuture<T> exceptionally(Function<Throwable, ? extends T> fn) {
        return this.toCompletableFuture().exceptionally(fn);
    }
}
