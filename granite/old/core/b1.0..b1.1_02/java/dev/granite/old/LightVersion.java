package dev.granite.old;

/** How LightUpdate.run differs between versions. */
final class LightVersion {
    /** the 3x3 blocks around a column must be loaded, not only the column */
    static final boolean NEEDS_NEIGHBORS = false;
    /** the box is cut to the world's height before its top edge is compared */
    static final boolean CUT_BOX = false;
    private LightVersion() { }
}
