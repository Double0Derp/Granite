package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ChunkAhead;
import dev.granite.old.ChunkKey;
import dev.granite.old.ChunkTable;
import dev.granite.old.Options;
import dev.granite.old.ServerChunks;
import java.util.Map;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.chunk.ServerChunkCache;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.storage.ChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheMixin implements ServerChunks {
    @Unique private static final boolean granite$fast = Options.on("fast-chunk-lookup");
    @Shadow private ServerWorld world;
    @Shadow private WorldChunk empty;
    @Shadow private Map chunksByPos;
    @Shadow public abstract WorldChunk loadChunk(int x, int z);
    @Shadow private ChunkStorage storage;
    @Shadow private ChunkSource generator;
    @Unique private final ChunkTable granite$table = new ChunkTable();
    @Unique private ChunkAhead granite$ahead;
    @Unique private boolean granite$aheadMade;

    @Override public ChunkTable granite$table() { return granite$table; }

    @Override public ChunkAhead granite$ahead() {
        if (!granite$aheadMade) { granite$aheadMade = true; granite$ahead = ChunkAhead.create(world, storage, generator); }
        return granite$ahead;
    }

    // Overwritten, not wrapped: these two run millions of times a second, and a wrapper makes an object for every call.
    /** @author Granite @reason look in the table */
    @Overwrite
    public boolean hasChunk(int x, int z) {
        return granite$fast ? granite$table.get(ChunkKey.of(x, z)) != null : chunksByPos.containsKey(ChunkKey.object(x, z));
    }

    /** @author Granite @reason look in the table */
    @Overwrite
    public WorldChunk getChunk(int x, int z) {
        WorldChunk c = granite$fast ? granite$table.get(ChunkKey.of(x, z)) : (WorldChunk) chunksByPos.get(ChunkKey.object(x, z));
        if (c != null) return c;
        return world.findingSpawnPoint ? loadChunk(x, z) : empty;
    }

    @WrapMethod(method = "loadChunk")
    private WorldChunk granite$loadChunk(int x, int z, Operation<WorldChunk> original) {
        ChunkAhead.Job outer = ChunkAhead.current; // decorating can load another chunk inside this call
        ChunkAhead.current = granite$ahead == null ? null : granite$ahead.take(x, z);
        try { return original.call(x, z); } finally { ChunkAhead.current = outer; }
    }

    @WrapOperation(method = "loadChunk", at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object granite$put(Map<Object, Object> map, Object key, Object chunk, Operation<Object> original) {
        granite$table.put(ChunkKey.of(key), (WorldChunk) chunk);
        return original.call(map, key, chunk);
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Ljava/util/Map;remove(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object granite$remove(Map<Object, Object> map, Object key, Operation<Object> original) {
        granite$table.remove(ChunkKey.of(key));
        return original.call(map, key);
    }
}
