package dev.granite.old;

import net.minecraft.block.Block;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.LightType;
import net.minecraft.world.LightUpdate;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

/**
 * LightUpdate.run with the same steps in the same order, but it finds the chunks once per box and then reads their arrays,
 * instead of finding a chunk about 15 times per block.
 */
public final class FastLight {
    public static final boolean ON = Options.on("fast-light");
    private static final int FAR = 31999000;

    private static int nibble(byte[] a, int i) { return (i & 1) == 0 ? a[i >> 1] & 15 : a[i >> 1] >> 4 & 15; }

    /** false: nothing was done, use the original */
    public static boolean run(LightUpdate u, World world) {
        if (!(world instanceof ServerWorld)) return false;
        ServerChunks source = (ServerChunks) ((ServerWorld) world).chunkCache;
        if (source == null) return false;
        ChunkTable table = source.granite$table();
        int minX = u.minX, minZ = u.minZ, maxX = u.maxX, maxZ = u.maxZ;
        if (minX < -FAR || minZ < -FAR || maxX > FAR || maxZ > FAR || maxX < minX || maxZ < minZ) return false;
        if ((maxX - minX + 1) * (u.maxY - u.minY + 1) * (maxZ - minZ + 1) > 32768) return false;

        int cx0 = minX - 1 >> 4, cz0 = minZ - 1 >> 4, w = (maxX + 1 >> 4) - cx0 + 1, d = (maxZ + 1 >> 4) - cz0 + 1;
        WorldChunk one = null; // most boxes are a single block well inside one chunk
        WorldChunk[] grid = null;
        if (w == 1 && d == 1) {
            one = table.get(ChunkKey.of(cx0, cz0));
            if (one == null) return true;
            if (odd(one)) return false;
        } else {
            grid = new WorldChunk[w * d];
            for (int i = 0; i < w; i++) for (int j = 0; j < d; j++) {
                WorldChunk c = table.get(ChunkKey.of(cx0 + i, cz0 + j));
                if (c != null && odd(c)) return false;
                grid[i * d + j] = c;
            }
        }

        LightType type = u.type;
        boolean sky = type == LightType.SKY;
        int outside = type.defaultValue;
        int from = Math.max(u.minY, 0), to = Math.min(u.maxY, 127);
        int top = LightVersion.CUT_BOX ? to : u.maxY;
        int[] opacities = Block.OPACITIES, lights = Block.LIGHT;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                WorldChunk c = one, cw = one, ce = one, cn = one, cs = one;
                if (grid != null) {
                    int gw = ((x - 1 >> 4) - cx0) * d, gx = ((x >> 4) - cx0) * d, ge = ((x + 1 >> 4) - cx0) * d;
                    int gn = (z - 1 >> 4) - cz0, gz = (z >> 4) - cz0, gs = (z + 1 >> 4) - cz0;
                    c = grid[gx + gz]; cw = grid[gw + gz]; ce = grid[ge + gz]; cn = grid[gx + gn]; cs = grid[gx + gs];
                    if (c == null) continue;
                    if (LightVersion.NEEDS_NEIGHBORS && (cw == null || ce == null || cn == null || cs == null
                        || grid[gw + gn] == null || grid[gw + gs] == null || grid[ge + gn] == null || grid[ge + gs] == null)) continue;
                }
                byte[] light = sky ? c.skyLight.data : c.blockLight.data, blocks = c.blocks;
                byte[] lw = light(cw, sky), le = light(ce, sky), ln = light(cn, sky), ls = light(cs, sky);
                int at = column(x, z), aw = column(x - 1, z), ae = column(x + 1, z), an = column(x, z - 1), as = column(x, z + 1);
                int height = c.heightMap[(z & 15) << 4 | x & 15] & 255;
                for (int y = from; y <= to; y++) {
                    int i = at | y, old = nibble(light, i), block = blocks[i] & 255;
                    int opacity = opacities[block], own = sky ? y >= height ? 15 : 0 : lights[block], now = 0;
                    if (opacity == 0) opacity = 1;
                    if (opacity < 15 || own != 0) {
                        if (lw != null) now = nibble(lw, aw | y);
                        if (le != null) now = Math.max(now, nibble(le, ae | y));
                        now = Math.max(now, y > 0 ? nibble(light, i - 1) : outside);
                        now = Math.max(now, y < 127 ? nibble(light, i + 1) : outside);
                        if (ln != null) now = Math.max(now, nibble(ln, an | y));
                        if (ls != null) now = Math.max(now, nibble(ls, as | y));
                        now = Math.max(Math.max(now - opacity, 0), own);
                    }
                    if (old == now) continue;
                    c.setLightAt(type, x & 15, y, z & 15, now);
                    world.notifyBlockChanged(x, y, z);
                    int next = Math.max(now - 1, 0);
                    spread(world, type, cw, x - 1, y, z, next);
                    spread(world, type, c, x, y - 1, z, next);
                    spread(world, type, cn, x, y, z - 1, next);
                    if (x + 1 >= maxX) spread(world, type, ce, x + 1, y, z, next);
                    if (y + 1 >= top) spread(world, type, c, x, y + 1, z, next);
                    if (z + 1 >= maxZ) spread(world, type, cs, x, y, z + 1, next);
                }
            }
        }
        return true;
    }

    /** a chunk whose arrays can't be read directly */
    private static boolean odd(WorldChunk c) {
        return c.getClass() != WorldChunk.class || c.blocks.length != 32768 || c.skyLight.data.length != 16384
            || c.blockLight.data.length != 16384 || c.heightMap.length != 256;
    }

    private static int column(int x, int z) { return (x & 15) << 11 | (z & 15) << 7; }

    private static byte[] light(WorldChunk c, boolean sky) { return c == null ? null : sky ? c.skyLight.data : c.blockLight.data; }

    /** World.updateLightIfOtherThan */
    private static void spread(World world, LightType type, WorldChunk c, int x, int y, int z, int light) {
        if (c == null || y < 0 || y > 127) return;
        int i = column(x, z) | y, is;
        if (type == LightType.SKY) {
            if (y >= (c.heightMap[(z & 15) << 4 | x & 15] & 255)) light = 15;
            is = nibble(c.skyLight.data, i);
        } else {
            light = Math.max(light, Block.LIGHT[c.blocks[i] & 255]);
            is = nibble(c.blockLight.data, i);
        }
        if (is != light) world.updateLight(type, x, y, z, x, y, z);
    }

    private FastLight() { }
}
