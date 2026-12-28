package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.granite.old.Ahead;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.chunk.storage.AlphaChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AlphaChunkStorage.class)
abstract class AlphaChunkStorageMixin implements Ahead.Storage {
    @Shadow private File dir;
    @Unique private Ahead granite$ahead;

    @WrapOperation(method = "loadChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/NbtIo;readCompressed(Ljava/io/InputStream;)Lnet/minecraft/nbt/NbtCompound;"))
    private NbtCompound granite$read(InputStream in, Operation<NbtCompound> original, @Local(ordinal = 0, argsOnly = true) int x, @Local(ordinal = 1, argsOnly = true) int z) throws IOException {
        NbtCompound ready = granite$ahead == null ? null : granite$ahead.file(x, z);
        if (ready == null) return original.call(in);
        in.close();
        return ready;
    }

    @Override public File granite$dir() { return dir; }
    @Override public void granite$ahead(Ahead ahead) { granite$ahead = ahead; }
}
