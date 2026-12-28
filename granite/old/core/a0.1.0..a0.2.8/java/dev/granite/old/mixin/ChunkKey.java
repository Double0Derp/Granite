package dev.granite.old.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.server.world.chunk.ServerChunkCache__ChunkPos")
interface ChunkKey {
    @Accessor("x") int granite$x();
    @Accessor("z") int granite$z();
}
