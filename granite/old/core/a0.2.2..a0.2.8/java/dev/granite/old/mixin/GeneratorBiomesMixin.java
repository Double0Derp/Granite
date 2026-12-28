package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.Ahead;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The world's biome source keeps its last result in shared arrays, so a worker's generator gets its own. */
@Mixin(value = OverworldChunkGenerator.class, priority = 1100)
abstract class GeneratorBiomesMixin {
    @Unique private BiomeSource granite$biomes;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void granite$loadBiomes(CallbackInfo ci) { Biome.getBiome(0.5, 0.5); } // sets up the biome table before workers need it

    @WrapOperation(method = {"getChunk", "generateHeightMap"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getBiomeSource()Lnet/minecraft/world/biome/source/BiomeSource;"))
    private BiomeSource granite$ownBiomes(World world, Operation<BiomeSource> original) {
        if (!((Ahead.Worker) this).granite$isWorker()) return original.call(world);
        if (granite$biomes == null) granite$biomes = new BiomeSource(world);
        return granite$biomes;
    }
}
