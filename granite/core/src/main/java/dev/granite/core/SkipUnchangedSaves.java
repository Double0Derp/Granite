package dev.granite.core;

/**
 * Vanilla marks every chunk it reads from disk as "unsaved" (restoring structure starts/references and the
 * status calls markUnsaved), so every loaded chunk is written back on unload even when nothing changed.
 * Granite clears that flag right after reading a chunk whose data is already in the current format.
 * Any real change afterwards (blocks, light, ticks, entities, upgrades) marks it unsaved again as normal.
 */
public final class SkipUnchangedSaves {
    public static final String UPGRADED_MARKER = "granite:upgraded";
    public interface Flag {
        boolean granite$wasUpgraded();
        void granite$setUpgraded(boolean v);
    }
    private SkipUnchangedSaves() { }
}
