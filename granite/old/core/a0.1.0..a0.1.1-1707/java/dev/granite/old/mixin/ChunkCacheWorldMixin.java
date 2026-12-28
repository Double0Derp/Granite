package dev.granite.old.mixin;

import dev.granite.old.Ahead;
import net.minecraft.server.world.chunk.ServerChunkCache;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ServerChunkCache.class)
abstract class ChunkCacheWorldMixin implements Ahead.Owned {
    @Shadow private World world;

    @Override public World granite$world() { return world; }
}
