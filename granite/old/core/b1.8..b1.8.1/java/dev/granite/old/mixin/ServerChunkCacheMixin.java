package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.ChunkLookup;
import dev.granite.old.ChunkTable;
import dev.granite.old.Options;
import dev.granite.old.ahead.Ahead;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.chunk.ServerChunkCache;
import net.minecraft.util.Long2ObjectHashMap;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.storage.ChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin implements ChunkLookup {
    @Shadow private Long2ObjectHashMap chunksByPos;
    @Unique private ChunkTable granite$table;
    @Unique private Ahead granite$ahead;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void granite$start(ServerWorld world, ChunkStorage storage, ChunkSource generator, CallbackInfo ci) {
        if (Options.on("fastChunkLookup")) this.chunksByPos = this.granite$table = new ChunkTable();
        this.granite$ahead = Ahead.create((ServerChunkCache) (Object) this, storage, generator);
    }

    @WrapOperation(method = "loadChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/ChunkSource;getChunk(II)Lnet/minecraft/world/chunk/WorldChunk;"))
    private WorldChunk granite$generated(ChunkSource generator, int chunkX, int chunkZ, Operation<WorldChunk> original) {
        WorldChunk ready = this.granite$ahead == null ? null : this.granite$ahead.terrain(generator, chunkX, chunkZ);
        return ready != null ? ready : original.call(generator, chunkX, chunkZ);
    }

    @Override public ChunkTable granite$table() { return this.granite$table; }
    @Override public Ahead granite$ahead() { return this.granite$ahead; }
}
