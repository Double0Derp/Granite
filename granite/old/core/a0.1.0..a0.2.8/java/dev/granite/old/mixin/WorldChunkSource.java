package dev.granite.old.mixin;

import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(World.class)
interface WorldChunkSource { @Accessor("chunkSource") ChunkSource granite$chunkSource(); }
