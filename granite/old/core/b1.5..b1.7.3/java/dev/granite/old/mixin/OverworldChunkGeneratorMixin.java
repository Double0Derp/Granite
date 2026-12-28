package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ahead.SeedRandom;
import dev.granite.old.ahead.Terrain;
import dev.granite.old.ahead.Unlit;
import java.util.Random;
import net.minecraft.world.World;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(OverworldChunkGenerator.class)
public abstract class OverworldChunkGeneratorMixin implements Terrain {
    @Shadow private Random random;
    @Shadow private World world;
    @Unique private BiomeSource granite$biomes;

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "(J)Ljava/util/Random;"))
    private Random granite$random(long seed) { return new SeedRandom(seed); }

    @WrapOperation(method = {"getChunk", "generateHeightMap"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getBiomeSource()Lnet/minecraft/world/biome/source/BiomeSource;"))
    private BiomeSource granite$ownBiomes(World world, Operation<BiomeSource> original) {
        return this.granite$biomes != null ? this.granite$biomes : original.call(world);
    }

    @Override public ChunkSource granite$copy() {
        OverworldChunkGenerator g = new OverworldChunkGenerator(this.world, this.world.getSeed());
        ((OverworldChunkGeneratorMixin) (Object) g).granite$biomes = new BiomeSource(this.world); // it keeps its last result in fields
        return g;
    }
    @Override public Object granite$extra(int chunkX, int chunkZ) { return null; }
    @Override public boolean granite$ready() { return true; }
    @Override public void granite$finish(WorldChunk chunk, Object extra) { ((Unlit) chunk).granite$lightBorder(); }
    @Override public Random granite$random() { return this.random; }
}
