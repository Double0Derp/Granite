package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.Options;
import java.util.Random;
import net.minecraft.world.World;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;
import net.minecraft.world.gen.feature.DungeonFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * These versions refuse every block change within 16 blocks of spawn, even while the world is generated. A dungeon there cannot
 * place its chest or spawner, looks for the chest anyway, and the original server dies. Here the dungeon stays unfinished.
 */
@Mixin(OverworldChunkGenerator.class)
abstract class DungeonNearSpawnMixin {
    @Unique private static final boolean ON = Options.on("fix-dungeon-crash-at-spawn");

    @WrapOperation(method = "populateChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/feature/DungeonFeature;place(Lnet/minecraft/world/World;Ljava/util/Random;III)Z"))
    private boolean granite$place(DungeonFeature dungeon, World world, Random random, int x, int y, int z, Operation<Boolean> original) {
        if (!ON || Math.abs(x - world.spawnPointX) > 24 || Math.abs(z - world.spawnPointZ) > 24) return original.call(dungeon, world, random, x, y, z);
        try {
            return original.call(dungeon, world, random, x, y, z);
        } catch (ClassCastException | NullPointerException e) {
            return false;
        }
    }
}
