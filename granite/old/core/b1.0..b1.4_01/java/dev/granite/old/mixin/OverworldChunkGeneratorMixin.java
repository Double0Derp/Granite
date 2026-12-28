package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ChunkAhead;
import dev.granite.old.Terrain;
import java.util.Random;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.Generator;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(OverworldChunkGenerator.class)
abstract class OverworldChunkGeneratorMixin implements Terrain {
    @Shadow private Random random;
    @Shadow private World world;
    @Shadow private Biome[] biomes;
    @Shadow private Generator cave;
    @Unique private BiomeSource granite$biomes;

    @Shadow public abstract void buildTerrain(int chunkX, int chunkZ, byte[] blocks, Biome[] biomes, double[] temperatures);
    @Shadow public abstract void buildSurfaces(int chunkX, int chunkZ, byte[] blocks, Biome[] biomes);

    @Override public void granite$setBiomes(BiomeSource source) { granite$biomes = source; }

    @WrapOperation(method = "generateHeightMap", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getBiomeSource()Lnet/minecraft/world/biome/source/BiomeSource;"))
    private BiomeSource granite$ownBiomes(World world, Operation<BiomeSource> original) {
        return granite$biomes != null ? granite$biomes : original.call(world);
    }

    /** getChunk up to the finished blocks */
    @Override public byte[] granite$terrain(int chunkX, int chunkZ) {
        random.setSeed(chunkX * 341873128712L + chunkZ * 132897987541L);
        byte[] blocks = new byte[32768];
        biomes = granite$biomes.getBiomes(biomes, chunkX * 16, chunkZ * 16, 16, 16);
        buildTerrain(chunkX, chunkZ, blocks, biomes, granite$biomes.temperatures);
        buildSurfaces(chunkX, chunkZ, blocks, biomes);
        cave.place((ChunkSource) this, world, chunkX, chunkZ, blocks);
        return blocks;
    }

    @WrapMethod(method = "getChunk")
    private WorldChunk granite$getChunk(int chunkX, int chunkZ, Operation<WorldChunk> original) {
        ChunkAhead.Job job = ChunkAhead.current;
        if (job == null || !job.isFor(chunkX, chunkZ) || job.terrain == null) return original.call(chunkX, chunkZ);
        byte[] blocks = job.terrain;
        job.terrain = null;
        WorldChunk chunk = new WorldChunk(world, blocks, chunkX, chunkZ);
        chunk.populateHeightMap();
        return chunk;
    }
}
