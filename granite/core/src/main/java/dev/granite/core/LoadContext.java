package dev.granite.core;

/** Marks that an entity is being constructed in order to be loaded from saved data that contains a Brain tag. */
public final class LoadContext {
    private static final ThreadLocal<Boolean> LOADING_WITH_BRAIN = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public static boolean loadingWithBrain() { return LOADING_WITH_BRAIN.get(); }
    public static boolean set(boolean v) { boolean old = LOADING_WITH_BRAIN.get(); LOADING_WITH_BRAIN.set(v); return old; }

    private LoadContext() { }
}
