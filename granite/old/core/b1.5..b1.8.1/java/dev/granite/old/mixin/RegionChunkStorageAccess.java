package dev.granite.old.mixin;

import java.io.File;
import net.minecraft.world.chunk.storage.RegionChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RegionChunkStorage.class)
public interface RegionChunkStorageAccess { @Accessor("dir") File granite$dir(); }
