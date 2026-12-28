package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ChunkAhead;
import dev.granite.old.ChunkReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.concurrent.Callable;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.storage.AlphaChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AlphaChunkStorage.class)
abstract class AlphaChunkStorageMixin implements ChunkReader {
    @Shadow private File dir;

    @Override public Callable<NbtCompound> granite$reader(int x, int z) {
        File file = new File(dir, Integer.toString(x & 63, 36) + "/" + Integer.toString(z & 63, 36)
            + "/c." + Integer.toString(x, 36) + "." + Integer.toString(z, 36) + ".dat");
        return () -> file.exists() ? NbtIo.readCompressed(new FileInputStream(file)) : null;
    }

    @WrapOperation(method = "loadChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/NbtIo;readCompressed(Ljava/io/InputStream;)Lnet/minecraft/nbt/NbtCompound;"))
    private NbtCompound granite$read(InputStream in, Operation<NbtCompound> original, World world, int x, int z) throws java.io.IOException {
        ChunkAhead.Job job = ChunkAhead.current;
        if (job == null || !job.isFor(x, z) || job.saved == null) return original.call(in);
        in.close();
        NbtCompound saved = job.saved;
        job.saved = null;
        return saved;
    }
}
