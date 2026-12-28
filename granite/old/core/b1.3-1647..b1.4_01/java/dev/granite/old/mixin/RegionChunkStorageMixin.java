package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ChunkAhead;
import dev.granite.old.ChunkReader;
import java.io.ByteArrayInputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.File;
import java.util.concurrent.Callable;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.World;
import net.minecraft.world.chunk.storage.RegionChunkStorage;
import net.minecraft.world.chunk.storage.RegionFile;
import net.minecraft.world.chunk.storage.RegionIo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RegionChunkStorage.class)
abstract class RegionChunkStorageMixin implements ChunkReader {
    @Shadow @Final private File dir;

    @Override public Callable<NbtCompound> granite$reader(int x, int z) {
        // opened here, on the server thread: opening one can close others, which must not happen in the middle of a save
        RegionFile file = RegionIo.getRegionFile(dir, x, z);
        return () -> {
            DataInputStream in = file.getChunkInputStream(x & 31, z & 31);
            return in == null ? null : NbtIo.read(in);
        };
    }

    @WrapOperation(method = "loadChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/storage/RegionIo;getChunkInputStream(Ljava/io/File;II)Ljava/io/DataInputStream;"))
    private DataInputStream granite$open(File dir, int x, int z, Operation<DataInputStream> original) {
        ChunkAhead.Job job = ChunkAhead.current;
        if (job == null || !job.isFor(x, z) || job.saved == null) return original.call(dir, x, z);
        return new DataInputStream(new ByteArrayInputStream(new byte[0]));
    }

    @WrapOperation(method = "loadChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/NbtIo;read(Ljava/io/DataInput;)Lnet/minecraft/nbt/NbtCompound;"))
    private NbtCompound granite$read(DataInput in, Operation<NbtCompound> original, World world, int x, int z) {
        ChunkAhead.Job job = ChunkAhead.current;
        if (job == null || !job.isFor(x, z) || job.saved == null) return original.call(in);
        NbtCompound saved = job.saved;
        job.saved = null;
        return saved;
    }
}
