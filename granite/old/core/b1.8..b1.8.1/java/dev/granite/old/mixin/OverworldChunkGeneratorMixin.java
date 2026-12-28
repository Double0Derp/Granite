package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ahead.BiomeStore;
import dev.granite.old.ahead.SeedRandom;
import dev.granite.old.ahead.Terrain;
import java.util.Random;
import net.minecraft.world.World;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;
import net.minecraft.world.gen.structure.MineshaftStructure;
import net.minecraft.world.gen.structure.StrongholdStructure;
import net.minecraft.world.gen.structure.VillageStructure;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(OverworldChunkGenerator.class)
public abstract class OverworldChunkGeneratorMixin implements Terrain {
    @Shadow private Random random;
    @Shadow private World world;
    @Shadow @Final private boolean placeStructures;
    @Shadow public StrongholdStructure stronghold;
    @Shadow public VillageStructure village;
    @Shadow public MineshaftStructure mineshaft;
    @Unique private BiomeSource granite$biomes;

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "(J)Ljava/util/Random;"))
    private Random granite$random(long seed) { return new SeedRandom(seed); }

    @WrapOperation(method = {"getChunk", "buildTerrain"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getBiomeSource()Lnet/minecraft/world/biome/source/BiomeSource;"))
    private BiomeSource granite$ownBiomes(World world, Operation<BiomeSource> original) {
        return this.granite$biomes != null ? this.granite$biomes : original.call(world);
    }

    /** Without structures: their list has to stay complete and in order, so the game's generator keeps doing them. */
    @Override public ChunkSource granite$copy() {
        OverworldChunkGenerator g = new OverworldChunkGenerator(this.world, this.world.getSeed(), false);
        ((OverworldChunkGeneratorMixin) (Object) g).granite$biomes = new BiomeSource(this.world);
        return g;
    }
    @Override public Random granite$random() { return this.random; }
    @Override public Object granite$extra(int chunkX, int chunkZ) {
        Object entry = ((BiomeStore) ((BiomeSourceAccess) this.granite$biomes).granite$cache()).granite$entry(chunkX, chunkZ);
        this.granite$biomes.tick(); // drops old entries
        return entry;
    }
    /**
     * The search for the stronghold places also reads leftovers in the shared arrays of the biome layers. So until it is done, which
     * is with the first new chunk, everything has to happen exactly as in the original.
     */
    @Override public boolean granite$ready() { return !this.placeStructures || ((StrongholdStructureAccess) this.stronghold).granite$found(); }
    @Override public void granite$finish(WorldChunk chunk, Object extra) {
        ((BiomeStore) ((BiomeSourceAccess) this.world.getBiomeSource()).granite$cache()).granite$adopt(chunk.chunkX, chunk.chunkZ, extra);
        if (!this.placeStructures) return;
        ChunkSource self = (ChunkSource) (Object) this;
        this.stronghold.place(self, this.world, chunk.chunkX, chunk.chunkZ, chunk.blocks);
        this.mineshaft.place(self, this.world, chunk.chunkX, chunk.chunkZ, chunk.blocks);
        this.village.place(self, this.world, chunk.chunkX, chunk.chunkZ, chunk.blocks);
    }
}
