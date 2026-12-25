package dev.granite.core.mixin;

import dev.granite.core.Compat;
import dev.granite.core.GraniteCore;
import dev.granite.core.RingCache;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkGeneratorStructureState.class)
public abstract class ChunkGeneratorStructureStateMixin {
    @Shadow @Final private RandomState randomState;
    @Shadow @Final private BiomeSource biomeSource;
    @Shadow @Final private long levelSeed;
    @Shadow @Final private long concentricRingsSeed;

    @Inject(method = "generateRingPositions", at = @At("HEAD"), cancellable = true)
    private void granite$ringCache(Holder<StructureSet> set, ConcentricRingsStructurePlacement placement,
                                   CallbackInfoReturnable<CompletableFuture<List<ChunkPos>>> cir) {
        if (placement.count() == 0) return;
        String key;
        try {
            key = RingCache.key(levelSeed, concentricRingsSeed, set, placement, biomeSource, randomState);
        } catch (Throwable t) {
            GraniteCore.LOG.warn("Structure ring cache disabled for {}: {}", Compat.name(set), t.toString());
            return;
        }
        List<ChunkPos> cached = RingCache.load(key, placement.count());
        if (cached != null) {
            GraniteCore.LOG.info("Loaded {} {} positions from cache", cached.size(), Compat.name(set));
            cir.setReturnValue(CompletableFuture.completedFuture(cached));
            return;
        }
        granite$pendingKey.set(key);
    }

    @Inject(method = "generateRingPositions", at = @At("RETURN"), cancellable = true)
    private void granite$ringStore(Holder<StructureSet> set, ConcentricRingsStructurePlacement placement,
                                   CallbackInfoReturnable<CompletableFuture<List<ChunkPos>>> cir) {
        String key = granite$pendingKey.get();
        if (key == null) return;
        granite$pendingKey.remove();
        cir.getReturnValue().thenAccept(list -> RingCache.save(key, list));
    }

    private static final ThreadLocal<String> granite$pendingKey = new ThreadLocal<>();
}
