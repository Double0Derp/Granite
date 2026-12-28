package dev.granite.old.light;

import dev.granite.old.ChunkLookup;
import dev.granite.old.ChunkTable;
import dev.granite.old.mixin.WorldAccess;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.LightType;
import net.minecraft.world.LightUpdate;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

/**
 * LightUpdate.run with the same steps in the same order, because the order decides the game's light. The difference: a column's
 * chunks are looked up once and their arrays are read directly, instead of up to 20 lookups through World for every block.
 */
public final class FastLight {
    private static final int EDGE = 31999000; // near the world border the game's own checks matter

    /** false: not handled, the original has to run. */
    public static boolean run(LightUpdate u, World world) {
        Object source = ((WorldAccess) world).granite$chunkSource();
        ChunkTable chunks = source instanceof ChunkLookup ? ((ChunkLookup) source).granite$table() : null;
        int minX = u.minX, maxX = u.maxX, minZ = u.minZ, maxZ = u.maxZ;
        if (chunks == null || minX < -EDGE || minZ < -EDGE || maxX > EDGE || maxZ > EDGE) return false;
        if ((maxX - minX + 1) * (u.maxY - u.minY + 1) * (maxZ - minZ + 1) > 32768) return false;
        List queue = ((WorldAccess) world).granite$lightUpdates();
        LightType type = u.type;
        boolean sky = type == LightType.SKY, spread = !sky || !world.dimension.noSky;
        int[] opacities = Block.OPACITIES, lights = Block.LIGHT;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            int cx = x >> 4, cz = z >> 4, lx = x & 15, lz = z & 15;
            WorldChunk c = chunk(chunks, cx, cz);
            if (c == null) continue;
            WorldChunk west = c, east = c, north = c, south = c;
            if (lx == 0) west = chunk(chunks, cx - 1, cz); else if (lx == 15) east = chunk(chunks, cx + 1, cz);
            if (lz == 0) north = chunk(chunks, cx, cz - 1); else if (lz == 15) south = chunk(chunks, cx, cz + 1);
            if (west == null || east == null || north == null || south == null) continue;
            // The game also wants the diagonal neighbours of a corner column.
            if ((lx == 0 || lx == 15) && (lz == 0 || lz == 15) && chunk(chunks, lx == 0 ? cx - 1 : cx + 1, lz == 0 ? cz - 1 : cz + 1) == null) continue;
            if (c.isEmpty()) continue;
            if (u.minY < 0) u.minY = 0;
            if (u.maxY >= 128) u.maxY = 127;
            int maxY = u.maxY, column = lx << 11 | lz << 7, height = c.heightMap[lz << 4 | lx] & 255;
            int westAt = (lx - 1 & 15) << 11 | lz << 7, eastAt = (lx + 1 & 15) << 11 | lz << 7;
            int northAt = lx << 11 | (lz - 1 & 15) << 7, southAt = lx << 11 | (lz + 1 & 15) << 7;
            byte[] blocks = c.blocks, mine = data(c, sky), w = data(west, sky), e = data(east, sky), n = data(north, sky), s = data(south, sky);
            for (int y = u.minY; y <= maxY; y++) {
                int id = blocks[column | y] & 255, opacity = opacities[id], own = sky ? y >= height ? 15 : 0 : lights[id], light = 0;
                if (opacity == 0) opacity = 1;
                if (opacity < 15 || own != 0) {
                    light = nibble(w, westAt | y);
                    light = Math.max(light, nibble(e, eastAt | y));
                    light = Math.max(light, nibble(mine, column | (y == 0 ? 0 : y - 1)));
                    light = Math.max(light, nibble(mine, column | (y == 127 ? 127 : y + 1)));
                    light = Math.max(light, nibble(n, northAt | y));
                    light = Math.max(light, nibble(s, southAt | y));
                    light = Math.max(Math.max(light - opacity, 0), own);
                }
                if (nibble(mine, column | y) == light) continue;
                c.setLightAt(type, lx, y, lz, light);
                world.notifyBlockChanged(x, y, z);
                if (!spread) continue;
                int next = Math.max(light - 1, 0);
                neighbour(queue, type, sky, west, w, westAt, x - 1, y, z, next);
                if (y > 0) neighbour(queue, type, sky, c, mine, column, x, y - 1, z, next);
                neighbour(queue, type, sky, north, n, northAt, x, y, z - 1, next);
                if (x + 1 >= maxX) neighbour(queue, type, sky, east, e, eastAt, x + 1, y, z, next);
                if (y + 1 >= maxY && y < 127) neighbour(queue, type, sky, c, mine, column, x, y + 1, z, next);
                if (z + 1 >= maxZ) neighbour(queue, type, sky, south, s, southAt, x, y, z + 1, next);
            }
        }
        return true;
    }

    private static WorldChunk chunk(ChunkTable t, int x, int z) { return (WorldChunk) t.at(ChunkPos.toInt(x, z)); }
    private static byte[] data(WorldChunk c, boolean sky) { return (sky ? c.skyLight : c.blockLight).data; }
    private static int nibble(byte[] d, int i) { return d[i >> 1] >> ((i & 1) << 2) & 15; }

    /** World.updateLightIfOtherThan */
    private static void neighbour(List queue, LightType type, boolean sky, WorldChunk c, byte[] light, int column, int x, int y, int z, int wanted) {
        if (sky) { if (y >= (c.heightMap[(z & 15) << 4 | x & 15] & 255)) wanted = 15; }
        else wanted = Math.max(wanted, Block.LIGHT[c.blocks[column | y] & 255]);
        if (nibble(light, column | y) == wanted || c.isEmpty()) return;
        // World.updateLight: join one of the last five updates or add a new one
        int size = queue.size();
        for (int i = size - 1, end = Math.max(0, size - 5); i >= end; i--) {
            LightUpdate u = (LightUpdate) queue.get(i);
            if (u.type == type && u.expand(x, y, z, x, y, z)) return;
        }
        queue.add(new LightUpdate(type, x, y, z, x, y, z));
        if (queue.size() > 1000000) {
            System.out.println("More than 1000000 updates, aborting lighting updates");
            queue.clear();
        }
    }
    private FastLight() { }
}
