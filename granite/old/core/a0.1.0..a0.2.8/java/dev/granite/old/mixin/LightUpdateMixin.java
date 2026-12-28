package dev.granite.old.mixin;

import dev.granite.old.Ahead;
import dev.granite.old.LightRules;
import dev.granite.old.Options;
import net.minecraft.block.Block;
import net.minecraft.world.LightType;
import net.minecraft.world.LightUpdate;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The game's light step, block by block in the same order, but it finds the five chunks once per column and reads their
 * arrays directly. Every change still goes through the world's own methods, so the queue of further updates is the same.
 */
@Mixin(LightUpdate.class)
abstract class LightUpdateMixin {
    @Unique private static final boolean ON = Options.on("fast-light");
    @Unique private static final int EDGE = 31999000;

    @Shadow @Final public LightType type;
    @Shadow public int minX;
    @Shadow public int minY;
    @Shadow public int minZ;
    @Shadow public int maxX;
    @Shadow public int maxY;
    @Shadow public int maxZ;

    @Inject(method = "run", at = @At("HEAD"), cancellable = true)
    private void granite$run(World world, CallbackInfo ci) {
        if (!ON) return;
        ChunkSource source = ((WorldChunkSource) world).granite$chunkSource();
        // the limits of the world have rules of their own; leave them to the game
        if (!(source instanceof Ahead.Cache) || minX < -EDGE || minZ < -EDGE || maxX > EDGE || maxZ > EDGE) return;
        Ahead.Cache chunks = (Ahead.Cache) source;
        ci.cancel();
        int e = LightRules.BOTH_ENDS;
        if ((maxX - minX + e) * (maxY - minY + e) * (maxZ - minZ + e) > 32768) return;
        boolean sky = type == LightType.SKY;
        int outside = type.defaultValue, bottom = Math.max(minY, 0), top = Math.min(maxY, 127);
        int[] opacities = Block.OPACITIES, lights = Block.LIGHT;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            WorldChunk c = chunks.granite$get(x >> 4, z >> 4);
            if (c == null) continue;
            int cx = x & 15, cz = z & 15, column = cx << 11 | cz << 7;
            byte[] blocks = c.blocks, own = granite$light(c, sky);
            byte[] west = cx > 0 ? own : granite$light(chunks.granite$get((x >> 4) - 1, z >> 4), sky);
            byte[] east = cx < 15 ? own : granite$light(chunks.granite$get((x >> 4) + 1, z >> 4), sky);
            byte[] north = cz > 0 ? own : granite$light(chunks.granite$get(x >> 4, (z >> 4) - 1), sky);
            byte[] south = cz < 15 ? own : granite$light(chunks.granite$get(x >> 4, (z >> 4) + 1), sky);
            int westAt = (cx - 1 & 15) << 11 | cz << 7, eastAt = (cx + 1 & 15) << 11 | cz << 7;
            int northAt = cx << 11 | (cz - 1 & 15) << 7, southAt = cx << 11 | (cz + 1 & 15) << 7;
            for (int y = bottom; y <= top; y++) {
                int was = granite$nibble(own, column | y), now = 0, block = blocks[column | y];
                int opacity = opacities[block];
                if (opacity == 0) opacity = 1;
                int emitted = sky ? y >= (c.heightMap[cz << 4 | cx] & 255) ? 15 : 0 : lights[block];
                if (opacity < 15 || emitted != 0) {
                    now = Math.max(granite$nibble(west, westAt | y), granite$nibble(east, eastAt | y));
                    now = Math.max(now, y > 0 ? granite$nibble(own, column | y - 1) : outside);
                    now = Math.max(now, y < 127 ? granite$nibble(own, column | y + 1) : outside);
                    now = Math.max(now, Math.max(granite$nibble(north, northAt | y), granite$nibble(south, southAt | y)));
                    now = Math.max(Math.max(now - opacity, 0), emitted);
                }
                if (was == now) continue;
                world.setLight(type, x, y, z, now);
                int next = Math.max(now - 1, 0);
                world.updateLightIfOtherThan(type, x - 1, y, z, next);
                world.updateLightIfOtherThan(type, x, y - 1, z, next);
                world.updateLightIfOtherThan(type, x, y, z - 1, next);
                if (x + 1 >= maxX) world.updateLightIfOtherThan(type, x + 1, y, z, next);
                if (y + 1 >= maxY) world.updateLightIfOtherThan(type, x, y + 1, z, next);
                if (z + 1 >= maxZ) world.updateLightIfOtherThan(type, x, y, z + 1, next);
            }
        }
    }

    @Unique private static byte[] granite$light(WorldChunk c, boolean sky) { return c == null ? null : (sky ? c.skyLight : c.blockLight).data; }

    @Unique private static int granite$nibble(byte[] light, int at) { return light == null ? 0 : light[at >> 1] >> ((at & 1) << 2) & 15; }
}
