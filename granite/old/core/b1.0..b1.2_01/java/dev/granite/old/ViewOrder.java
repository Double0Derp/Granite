package dev.granite.old;

public final class ViewOrder {
    /** x and z offsets of the chunks around a joining player, in the order the game loads them: row by row */
    public static int[] around(int view) {
        int side = 2 * view + 1;
        int[] r = new int[side * side * 2];
        for (int i = 0; i < side * side; i++) { r[2 * i] = i / side - view; r[2 * i + 1] = i % side - view; }
        return r;
    }
    private ViewOrder() { }
}
