package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ChunksAhead;
import net.minecraft.world.World;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;
import net.minecraft.world.gen.structure.MineshaftStructure;
import net.minecraft.world.gen.structure.StrongholdStructure;
import net.minecraft.world.gen.structure.TempleStructure;
import net.minecraft.world.gen.structure.VillageStructure;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OverworldChunkGenerator.class)
abstract class TerrainMixin implements ChunksAhead.Terrain {
    @Shadow private World world;
    @Shadow @Final private boolean placeStructures;
    @Shadow private StrongholdStructure stronghold;
    @Shadow private VillageStructure village;
    @Shadow private MineshaftStructure mineshaft;
    @Shadow private TempleStructure temple;
    @Unique private BiomeSource granite$own;

    @Override public void granite$worker(BiomeSource own) { granite$own = own; }

    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getBiomeSource()Lnet/minecraft/world/biome/source/BiomeSource;"))
    private BiomeSource granite$biomes(World w, Operation<BiomeSource> original) { return granite$own != null ? granite$own : original.call(w); }

    // Here the structures only note where they start, in the generator that later builds them, so that part stays on the server thread.
    @Inject(method = "getChunk", at = @At("HEAD"), cancellable = true)
    private void granite$prepared(int x, int z, CallbackInfoReturnable<WorldChunk> cir) {
        if (granite$own != null) return;
        WorldChunk chunk = ChunksAhead.terrain(world, x, z);
        if (chunk == null) return;
        if (placeStructures) {
            ChunkSource self = (ChunkSource) (Object) this; byte[] none = new byte[0];
            mineshaft.place(self, world, x, z, none); village.place(self, world, x, z, none); stronghold.place(self, world, x, z, none); temple.place(self, world, x, z, none);
        }
        cir.setReturnValue(chunk);
    }
}
