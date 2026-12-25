package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.granite.core.Compat;
import dev.granite.core.SkipUnchangedSaves;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.spongepowered.asm.mixin.Mixin;

/** Remembers when a stored chunk had to be upgraded from an older version, so it is still written back once. */
@Mixin(ChunkStorage.class)
public abstract class ChunkStorageMixin {
    @WrapMethod(method = "upgradeChunkTag")
    private CompoundTag granite$markUpgraded(ResourceKey<Level> dimension, Supplier<DimensionDataStorage> storage, CompoundTag tag,
                                             Optional<?> generator, Operation<CompoundTag> op) {
        int before = NbtUtils.getDataVersion(tag, -1);
        CompoundTag result = op.call(dimension, storage, tag, generator);
        if (before != Compat.dataVersion() && result != null) result.putBoolean(SkipUnchangedSaves.UPGRADED_MARKER, true);
        return result;
    }
}
