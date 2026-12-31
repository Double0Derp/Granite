package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.granite.core.rust.TerrainFill;
import dev.granite.core.rust.TerrainPlan;
import dev.granite.core.rust.TerrainPlanHolder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Lets Rust work out the terrain's density, block by block (see TerrainFill). */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class RustTerrainMixin {
    @Shadow @Final private Holder<NoiseGeneratorSettings> settings;
    @Shadow private NoiseChunk createNoiseChunk(ChunkAccess chunk, StructureManager structures, Blender blender, RandomState random) { throw new AssertionError(); }

    @WrapMethod(method = "doFill")
    private ChunkAccess granite$fill(Blender blender, StructureManager structures, RandomState random, ChunkAccess chunk, int cellMinY, int cellsY, Operation<ChunkAccess> original) {
        TerrainPlan plan = ((TerrainPlanHolder) (Object) random).granite$terrainPlan();
        // Chunks next to an older world's terrain are blended, which stays in Java.
        if (plan != null && blender == Blender.empty()) {
            NoiseChunk noise = chunk.getOrCreateNoiseChunk(c -> this.createNoiseChunk(c, structures, blender, random));
            if (TerrainFill.fill(plan, noise, chunk, this.settings.value().defaultBlock(), random.router().veinGap(), random.oreRandom(), cellMinY, cellsY)) return chunk;
        }
        return original.call(blender, structures, random, chunk, cellMinY, cellsY);
    }
}
