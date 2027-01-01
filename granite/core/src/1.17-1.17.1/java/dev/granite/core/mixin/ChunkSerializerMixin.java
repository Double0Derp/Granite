package dev.granite.core.mixin;

import dev.granite.core.SkipUnchangedSaves;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Clears the "unsaved" mark that reading a chunk leaves on it, unless it was upgraded or asks to be saved. */
// Late priority: Starlight and ScalableLux mark the chunk again in their own hook at the end of read.
@Mixin(value = ChunkSerializer.class, priority = 2000)
public abstract class ChunkSerializerMixin {
    @Inject(method = "read", at = @At("RETURN"))
    private static void granite$clearLoadDirtyFlag(ServerLevel level, StructureManager structures, PoiManager poi, ChunkPos pos, CompoundTag tag,
                                                   CallbackInfoReturnable<ProtoChunk> cir) {
        if (tag.getBoolean(SkipUnchangedSaves.UPGRADED_MARKER) || tag.getBoolean("shouldSave")) return;
        ProtoChunk chunk = cir.getReturnValue();
        if (chunk instanceof ImposterProtoChunk imposter) imposter.getWrapped().setUnsaved(false);
        chunk.setUnsaved(false);
    }
}
