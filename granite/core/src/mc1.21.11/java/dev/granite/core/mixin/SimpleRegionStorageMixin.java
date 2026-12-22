package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.granite.core.SkipUnchangedSaves;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Mixin;

/** Remembers when stored data had to be upgraded from an older version, so it is still written back once (1.21.11). */
@Mixin(SimpleRegionStorage.class)
public abstract class SimpleRegionStorageMixin {
    @WrapMethod(method = "upgradeChunkTag(Lnet/minecraft/nbt/CompoundTag;ILnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;")
    private CompoundTag granite$markUpgraded(CompoundTag tag, int defaultVersion, CompoundTag context, Operation<CompoundTag> op) {
        int before = NbtUtils.getDataVersion(tag, defaultVersion);
        CompoundTag result = op.call(tag, defaultVersion, context);
        if (before != SharedConstants.getCurrentVersion().dataVersion().version() && result != null) {
            result.putBoolean(SkipUnchangedSaves.UPGRADED_MARKER, true);
        }
        return result;
    }
}
