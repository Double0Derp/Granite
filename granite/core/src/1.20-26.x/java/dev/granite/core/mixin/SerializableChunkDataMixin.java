package dev.granite.core.mixin;

import dev.granite.core.SkipUnchangedSaves;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Late priority: Starlight and ScalableLux mark the chunk again in their own hook at the end of read.
@Mixin(value = SerializableChunkData.class, priority = 2000)
public abstract class SerializableChunkDataMixin implements SkipUnchangedSaves.Flag {
    @Unique private boolean granite$upgraded;

    @Override public boolean granite$wasUpgraded() { return granite$upgraded; }
    @Override public void granite$setUpgraded(boolean v) { granite$upgraded = v; }

    @Inject(method = "parse", at = @At("RETURN"))
    private static void granite$rememberUpgrade(LevelHeightAccessor level, PalettedContainerFactory factory, CompoundTag tag,
                                                CallbackInfoReturnable<SerializableChunkData> cir) {
        SerializableChunkData data = cir.getReturnValue();
        if (data != null && tag.contains(SkipUnchangedSaves.UPGRADED_MARKER)) {
            ((SkipUnchangedSaves.Flag) (Object) data).granite$setUpgraded(true);
        }
    }

    @Inject(method = "read", at = @At("RETURN"))
    private void granite$clearLoadDirtyFlag(ServerLevel level, PoiManager poi, RegionStorageInfo info, ChunkPos pos,
                                            CallbackInfoReturnable<ProtoChunk> cir) {
        if (granite$upgraded) return; // upgraded from an older version: let vanilla write the new format back
        ProtoChunk chunk = cir.getReturnValue();
        if (chunk instanceof ImposterProtoChunk imposter) imposter.getWrapped().tryMarkSaved();
        chunk.tryMarkSaved();
    }
}
