package dev.granite.old.mixin;

import dev.granite.old.ChunksAhead;
import dev.granite.old.Options;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.datafix.DataFixerUpper;
import net.minecraft.util.datafix.References;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.storage.AnvilChunkStorage;
import net.minecraft.world.chunk.storage.RegionIo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hands the server thread the saved chunk a worker has already read, unpacked and brought up to date. */
@Mixin(AnvilChunkStorage.class)
abstract class StorageMixin implements ChunksAhead.Storage {
    @Shadow @Final private Map<ChunkPos, NbtCompound> chunkSaveQueue;
    @Shadow @Final private Set<ChunkPos> queuedChunks;  // the ones being written at this moment
    @Shadow @Final private File dir;
    @Shadow @Final private DataFixerUpper dfu;
    @Unique private static final boolean granite$SAFE = Options.on("safe-reload");

    @Override public NbtCompound granite$read(int x, int z) throws Exception {
        if (!new File(dir, "region/r." + (x >> 5) + "." + (z >> 5) + ".mca").exists()) return null;
        DataInputStream in = RegionIo.getChunkInputStream(dir, x, z);
        if (in != null) return dfu.run(References.CHUNK, NbtIo.read(in));
        if (RegionIo.getRegionFile(dir, x, z).hasChunkData(x & 31, z & 31)) throw new IOException("unreadable");
        return null;
    }
    @Override public boolean granite$unwritten(int x, int z) {
        ChunkPos pos = new ChunkPos(x, z);
        return chunkSaveQueue.containsKey(pos) || queuedChunks.contains(pos) || chunkSaveQueue.containsKey(pos);
    }

    /** The original reads the old version of a chunk that is being written right now, and forgets a save that comes at that moment. */
    @Unique private void granite$settle(ChunkPos pos) {
        if (!granite$SAFE || !queuedChunks.contains(pos)) return;
        long until = System.nanoTime() + 5000000000L;
        while (queuedChunks.contains(pos) && System.nanoTime() < until) try { Thread.sleep(1); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
    }
    @Inject(method = "loadChunk(Lnet/minecraft/world/World;II)Lnet/minecraft/world/chunk/WorldChunk;", at = @At("HEAD"), cancellable = true)
    private void granite$prepared(World world, int x, int z, CallbackInfoReturnable<WorldChunk> cir) {
        granite$settle(new ChunkPos(x, z));
        if (!ChunksAhead.ready(this, x, z)) return;
        NbtCompound nbt = ChunksAhead.saved();
        cir.setReturnValue(nbt == null ? null : loadChunk(world, x, z, nbt));
    }
    @Shadow protected abstract WorldChunk loadChunk(World world, int x, int z, NbtCompound nbt);

    @Inject(method = "queueChunkSave", at = @At("HEAD"))
    private void granite$keep(ChunkPos pos, NbtCompound nbt, CallbackInfo ci) { granite$settle(pos); }
}
