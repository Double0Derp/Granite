package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.granite.old.Ahead;
import dev.granite.old.ChunkTable;
import dev.granite.old.Options;
import java.util.Map;
import net.minecraft.server.world.chunk.ServerChunkCache;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.storage.ChunkStorage;
import net.minecraft.world.gen.chunk.OverworldChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Finds loaded chunks through ChunkTable and takes prepared terrain. The game's own map is still kept up to date. */
@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheMixin implements Ahead.Cache {
    @Unique private static final boolean FAST = Options.on("fast-chunk-lookup");
    @Unique private static final boolean TERRAIN = Options.on("terrain-ahead"), FILES = Options.on("chunk-files-ahead");

    @Shadow private ChunkSource generator;
    @Shadow private ChunkStorage storage;
    @Shadow private WorldChunk empty;

    @Shadow public abstract WorldChunk loadChunk(int x, int z);
    @Shadow public abstract boolean hasChunk(int x, int z);

    @Unique private final ChunkTable granite$table = new ChunkTable();
    @Unique private Ahead granite$ahead;

    @Inject(method = "hasChunk", at = @At("HEAD"), cancellable = true)
    private void granite$has(int x, int z, CallbackInfoReturnable<Boolean> cir) {
        if (FAST) cir.setReturnValue(granite$table.get(x, z) != null);
    }

    @Inject(method = "getChunk", at = @At("HEAD"), cancellable = true)
    private void granite$find(int x, int z, CallbackInfoReturnable<WorldChunk> cir) {
        if (!FAST) return;
        WorldChunk c = granite$table.get(x, z);
        if (c == null) c = ((Ahead.Owned) this).granite$world().findingSpawnPoint ? loadChunk(x, z) : empty;
        cir.setReturnValue(c);
    }

    @Inject(method = "loadChunk", at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private void granite$added(int x, int z, CallbackInfoReturnable<WorldChunk> cir, @Local WorldChunk chunk) {
        granite$table.put(x, z, chunk);
        if (granite$ahead != null) granite$ahead.forget(x, z);
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Ljava/util/Map;remove(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object granite$removed(Map map, Object key, Operation<Object> original) {
        Object old = original.call(map, key);
        if (old != null) granite$table.remove(((ChunkKey) key).granite$x(), ((ChunkKey) key).granite$z());
        return old;
    }

    @WrapOperation(method = "loadChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/ChunkSource;getChunk(II)Lnet/minecraft/world/chunk/WorldChunk;"))
    private WorldChunk granite$terrain(ChunkSource source, int x, int z, Operation<WorldChunk> original) {
        WorldChunk c = granite$ahead == null ? null : granite$ahead.terrain(x, z);
        if (c == null) return original.call(source, x, z);
        c.populateHeightMap(); // the generator's last step; it queues light updates, so it runs here
        return c;
    }

    @Override public void granite$prepare(int cx, int cz, int radius) {
        if (granite$ahead == null) {
            boolean terrain = TERRAIN && generator instanceof OverworldChunkGenerator, files = FILES && storage instanceof Ahead.Storage;
            if (!terrain && !files || !(storage instanceof Ahead.Storage) || Runtime.getRuntime().availableProcessors() < 2) return;
            granite$ahead = new Ahead(((Ahead.Owned) this).granite$world(), ((Ahead.Storage) storage).granite$dir(), terrain, files);
            ((Ahead.Storage) storage).granite$ahead(granite$ahead);
        }
        for (int x = cx - radius; x <= cx + radius; x++) for (int z = cz - radius; z <= cz + radius; z++) if (!hasChunk(x, z)) granite$ahead.request(x, z);
    }

    @Override public WorldChunk granite$get(int x, int z) { return granite$table.get(x, z); }
}
