package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import dev.granite.old.ChunksAhead;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;
import net.minecraft.world.gen.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Starts a new chunk from the bare terrain and the biomes a worker has already made. */
@Mixin(OverworldChunkGenerator.class)
abstract class TerrainMixin implements ChunksAhead.Terrain {
    @Shadow private World world;
    @Unique private BiomeSource granite$own;

    @Override public void granite$worker(BiomeSource own) { granite$own = own; }

    @WrapOperation(method = "buildTerrain", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getBiomeSource()Lnet/minecraft/world/biome/source/BiomeSource;"))
    private BiomeSource granite$source(World w, Operation<BiomeSource> original) { return granite$own != null ? granite$own : original.call(w); }

    @WrapOperation(method = "getChunk(II)Lnet/minecraft/world/chunk/WorldChunk;", at = @At(value = "NEW", target = "net/minecraft/world/gen/chunk/ProtoChunk"))
    private ProtoChunk granite$blocks(Operation<ProtoChunk> original, @Local(argsOnly = true, ordinal = 0) int x, @Local(argsOnly = true, ordinal = 1) int z,
                                      @Share("ready") LocalBooleanRef ready) {
        ProtoChunk blocks = ChunksAhead.terrain(world, x, z);
        if (blocks == null) return original.call();
        ready.set(true);
        return blocks;
    }

    @WrapOperation(method = "getChunk(II)Lnet/minecraft/world/chunk/WorldChunk;", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/chunk/OverworldChunkGenerator;buildTerrain(IILnet/minecraft/world/gen/chunk/ProtoChunk;)V"))
    private void granite$terrain(OverworldChunkGenerator self, int x, int z, ProtoChunk blocks, Operation<Void> original, @Share("ready") LocalBooleanRef ready) {
        if (!ready.get()) original.call(self, x, z, blocks);
    }

    @WrapOperation(method = "getChunk(II)Lnet/minecraft/world/chunk/WorldChunk;", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/biome/source/BiomeSource;getBiomes([Lnet/minecraft/world/biome/Biome;IIII)[Lnet/minecraft/world/biome/Biome;"))
    private Biome[] granite$biomes(BiomeSource source, Biome[] reuse, int x, int z, int sizeX, int sizeZ, Operation<Biome[]> original, @Share("ready") LocalBooleanRef ready) {
        return ready.get() ? ChunksAhead.biomes() : original.call(source, reuse, x, z, sizeX, sizeZ);
    }
}
