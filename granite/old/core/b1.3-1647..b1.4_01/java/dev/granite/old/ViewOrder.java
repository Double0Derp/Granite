package dev.granite.old;

public final class ViewOrder {
    /** x and z offsets of the chunks around a joining player, in the order the game loads them: a spiral from the player */
    public static int[] around(int view) {
        int side = 2 * view + 1, n = 2, x = 0, z = 0;
        int[] r = new int[side * side * 2], stepX = {1, 0, -1, 0}, stepZ = {0, 1, 0, -1};
        for (int turn = 0; n < r.length; turn++) {
            for (int i = 0; i < turn / 2 + 1 && n < r.length; i++) {
                r[n++] = x += stepX[turn % 4];
                r[n++] = z += stepZ[turn % 4];
            }
        }
        return r;
    }
    private ViewOrder() { }
}
