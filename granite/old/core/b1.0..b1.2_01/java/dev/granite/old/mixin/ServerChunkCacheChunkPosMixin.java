package dev.granite.old.mixin;

import dev.granite.old.ChunkKey;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "net.minecraft.server.world.chunk.ServerChunkCache__ChunkPos")
abstract class ServerChunkCacheChunkPosMixin implements ChunkKey.Position {
    @Shadow @Final public int x;
    @Shadow @Final public int z;
    @Override public int granite$x() { return x; }
    @Override public int granite$z() { return z; }
}
