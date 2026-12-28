package dev.granite.old.light;

import dev.granite.old.ChunkLookup;
import dev.granite.old.ChunkTable;
import dev.granite.old.mixin.WorldAccess;
import net.minecraft.block.Block;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

/**
 * World.updateLight with the same two passes in the same order (first take away light that lost its source, then spread), because
 * the order decides what the game ends up with. The difference: the up to 16 chunks it can reach are looked up once and kept
 * for the next call, and their arrays are read directly.
 */
public final class FastLight {
    private static final int EDGE = 29999000; // near the world border the game's own checks matter
    private static final int[] DX = {0, 0, 0, 0, -1, 1}, DY = {0, 0, -1, 1, 0, 0}, DZ = {-1, 1, 0, 0, 0, 0};
    private final int[] queue = new int[32768];
    private final WorldChunk[] near = new WorldChunk[16];
    private ChunkTable table;
    private int nearX, nearZ, changes = -1;

    /** false: not handled, the original has to run. */
    public boolean update(World world, LightType type, int x, int y, int z) {
        Object source = ((WorldAccess) world).granite$chunkSource();
        ChunkTable t = source instanceof ChunkLookup ? ((ChunkLookup) source).granite$table() : null;
        if (t == null || x < -EDGE || z < -EDGE || x > EDGE || z > EDGE) return false;
        if (y < -17 || y >= 145) return true; // the game finds nothing loaded there
        int cx = x - 18 >> 4, cz = z - 18 >> 4;
        if (t != this.table || t.changes() != this.changes || cx != this.nearX || cz != this.nearZ) {
            for (int i = 0; i < 16; i++) this.near[i] = (WorldChunk) t.get(ChunkPos.toLong(cx + (i >> 2), cz + (i & 3)));
            this.table = t; this.changes = t.changes(); this.nearX = cx; this.nearZ = cz;
        }
        for (int i = (x - 17 >> 4) - cx; i <= (x + 17 >> 4) - cx; i++) for (int j = (z - 17 >> 4) - cz; j <= (z + 17 >> 4) - cz; j++)
            if (this.near[i << 2 | j] == null) return true;

        boolean sky = type == LightType.SKY;
        int[] q = this.queue;
        int head = 0, tail = 0, old = light(sky, x, y, z), now = wanted(sky, x, y, z);
        // An entry: position relative to the start, 6 bits each with 32 as zero, and the light it had.
        if (now > old) q[tail++] = pack(0, 0, 0);
        else if (now < old) {
            q[tail++] = pack(0, 0, 0) | old << 18;
            while (head < tail) {
                int e = q[head++], dx = (e & 63) - 32, dy = (e >> 6 & 63) - 32, dz = (e >> 12 & 63) - 32, had = e >> 18 & 15;
                if (light(sky, x + dx, y + dy, z + dz) != had) continue;
                set(world, type, x + dx, y + dy, z + dz, 0);
                if (--had <= 0 || Math.abs(dx) + Math.abs(dy) + Math.abs(dz) >= 17) continue;
                for (int d = 0; d < 6; d++) {
                    int nx = dx + DX[d], ny = dy + DY[d], nz = dz + DZ[d];
                    if (light(sky, x + nx, y + ny, z + nz) == had) q[tail++] = pack(nx, ny, nz) | had << 18;
                }
            }
            head = 0; // every place that was emptied is looked at again
        }
        while (head < tail) {
            int e = q[head++], dx = (e & 63) - 32, dy = (e >> 6 & 63) - 32, dz = (e >> 12 & 63) - 32, px = x + dx, py = y + dy, pz = z + dz;
            int has = light(sky, px, py, pz), gets = wanted(sky, px, py, pz);
            if (gets == has) continue;
            set(world, type, px, py, pz, gets);
            if (gets < has || Math.abs(dx) + Math.abs(dy) + Math.abs(dz) >= 17 || tail >= q.length - 6) continue;
            if (light(sky, px - 1, py, pz) < gets) q[tail++] = pack(dx - 1, dy, dz);
            if (light(sky, px + 1, py, pz) < gets) q[tail++] = pack(dx + 1, dy, dz);
            if (light(sky, px, py - 1, pz) < gets) q[tail++] = pack(dx, dy - 1, dz);
            if (light(sky, px, py + 1, pz) < gets) q[tail++] = pack(dx, dy + 1, dz);
            if (light(sky, px, py, pz - 1) < gets) q[tail++] = pack(dx, dy, dz - 1);
            if (light(sky, px, py, pz + 1) < gets) q[tail++] = pack(dx, dy, dz + 1);
        }
        return true;
    }

    private static int pack(int dx, int dy, int dz) { return dx + 32 + (dy + 32 << 6) + (dz + 32 << 12); }
    private WorldChunk at(int x, int z) { return this.near[(x >> 4) - this.nearX << 2 | (z >> 4) - this.nearZ]; }

    private int light(boolean sky, int x, int y, int z) {
        WorldChunk c = at(x, z);
        if (c == null) return 0;
        int i = (x & 15) << 11 | (z & 15) << 7 | (y < 0 ? 0 : y > 127 ? 127 : y);
        return (sky ? c.skyLight : c.blockLight).data[i >> 1] >> ((i & 1) << 2) & 15;
    }

    private void set(World world, LightType type, int x, int y, int z, int light) {
        WorldChunk c = at(x, z);
        if (y < 0 || y > 127 || c == null) return;
        c.setLightAt(type, x & 15, y, z & 15, light);
        world.notifyBlockChanged(x, y, z);
    }

    /** The light a block should have: its own, or the brightest neighbour's less what it swallows. */
    private int wanted(boolean sky, int x, int y, int z) {
        WorldChunk c = at(x, z);
        if (sky && y >= (c.heightMap[(z & 15) << 4 | x & 15] & 255)) return 15;
        int id = y < 0 || y > 127 ? 0 : c.blocks[(x & 15) << 11 | (z & 15) << 7 | y] & 255, own = sky ? 0 : Block.LIGHT[id], swallows = Math.max(1, Block.OPACITIES[id]);
        if (swallows >= 15) return own;
        int m = Math.max(Math.max(light(sky, x - 1, y, z), light(sky, x + 1, y, z)), Math.max(light(sky, x, y - 1, z), light(sky, x, y + 1, z)));
        return Math.max(own, Math.max(m, Math.max(light(sky, x, y, z - 1), light(sky, x, y, z + 1))) - swallows);
    }
}
