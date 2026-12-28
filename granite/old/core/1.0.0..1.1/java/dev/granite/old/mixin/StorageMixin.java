package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ChunksAhead;
import dev.granite.old.Options;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.storage.RegionChunkStorage;
import net.minecraft.world.chunk.storage.RegionIo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands the server thread the saved chunk a worker has already read and unpacked. */
@Mixin(RegionChunkStorage.class)
abstract class StorageMixin implements ChunksAhead.Storage {
    @Shadow @Final private File dir;
    @Shadow private Set queuedChunks;
    @Shadow private Object lock;
    @Unique private static final DataInputStream granite$READ = new DataInputStream(null);  // stands for "already read"
    @Unique private Set<Long> granite$unwritten;

    // Set here: Mixin loses a starting value written on the field itself in this class.
    @Inject(method = "<init>", at = @At("RETURN"))
    private void granite$init(CallbackInfo ci) { granite$unwritten = ConcurrentHashMap.newKeySet(); }

    @Unique private static final boolean granite$SAFE = Options.on("safe-reload");
    @Unique private long granite$writing;

    @Override public NbtCompound granite$read(int x, int z) throws Exception {
        if (!new File(dir, "region/r." + (x >> 5) + "." + (z >> 5) + ".mcr").exists()) return null;
        DataInputStream in = RegionIo.getChunkInputStream(dir, x, z);
        if (in != null) return NbtIo.read(in);
        if (RegionIo.getRegionFile(dir, x, z).hasChunkData(x & 31, z & 31)) throw new IOException("unreadable");
        return null;
    }
    @Override public boolean granite$unwritten(int x, int z) {
        if (granite$unwritten.contains(ChunkPos.toLong(x, z))) return true;
        synchronized (lock) { return queuedChunks.contains(new ChunkPos(x, z)); }
    }

    @WrapOperation(method = "loadChunk(Lnet/minecraft/world/World;II)Lnet/minecraft/world/chunk/WorldChunk;", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/storage/RegionIo;getChunkInputStream(Ljava/io/File;II)Ljava/io/DataInputStream;"))
    private DataInputStream granite$open(File dir, int x, int z, Operation<DataInputStream> original) {
        // The original reads the old version here, or none and makes the chunk anew, if this one is just being written.
        Long key = ChunkPos.toLong(x, z);
        if (granite$SAFE && granite$unwritten.contains(key)) {
            long until = System.nanoTime() + 5000000000L;
            while (granite$unwritten.contains(key) && System.nanoTime() < until) try { Thread.sleep(1); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            granite$unwritten.remove(key);
        }
        if (!ChunksAhead.ready(this, x, z)) return original.call(dir, x, z);
        return ChunksAhead.saved() == null ? null : granite$READ;
    }
    @WrapOperation(method = "loadChunk(Lnet/minecraft/world/World;II)Lnet/minecraft/world/chunk/WorldChunk;", at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/NbtIo;read(Ljava/io/DataInput;)Lnet/minecraft/nbt/NbtCompound;"))
    private NbtCompound granite$unpack(DataInput in, Operation<NbtCompound> original) { return in == granite$READ ? ChunksAhead.saved() : original.call(in); }

    // A chunk leaves the save queue before it is in the file; remember it until it is really written.
    @Inject(method = "queueChunkSave", at = @At("RETURN"))
    private void granite$queued(ChunkPos pos, NbtCompound nbt, CallbackInfo ci) { if (granite$SAFE || ChunksAhead.ON) granite$unwritten.add(ChunkPos.toLong(pos.x, pos.z)); }
    @WrapOperation(method = "saveChunk(Lnet/minecraft/world/chunk/storage/RegionChunkStorage__ChunkNbt;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/storage/RegionIo;getChunkOutputStream(Ljava/io/File;II)Ljava/io/DataOutputStream;"))
    private DataOutputStream granite$write(File dir, int x, int z, Operation<DataOutputStream> original) { granite$writing = ChunkPos.toLong(x, z); return original.call(dir, x, z); }
    @Inject(method = "saveChunk(Lnet/minecraft/world/chunk/storage/RegionChunkStorage__ChunkNbt;)V", at = @At("RETURN"))
    private void granite$written(CallbackInfo ci) { granite$unwritten.remove(granite$writing); }
}
