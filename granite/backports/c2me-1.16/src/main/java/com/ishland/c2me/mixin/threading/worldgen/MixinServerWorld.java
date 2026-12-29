package com.ishland.c2me.mixin.threading.worldgen;

import com.ibm.asyncutil.locks.AsyncLock;
import com.ishland.c2me.common.util.ChunkLocks;
import com.ishland.c2me.common.threading.worldgen.IWorldGenLockable;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
public class MixinServerWorld implements IWorldGenLockable {

    private volatile AsyncLock worldGenSingleThreadedLock = null;
    private volatile ChunkLocks worldGenChunkLock = null;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void initWorldGenSingleThreadedLock(CallbackInfo ci) {
        worldGenSingleThreadedLock = AsyncLock.createFair();
        worldGenChunkLock = new ChunkLocks();
    }

    @Override
    public AsyncLock getWorldGenSingleThreadedLock() {
        return worldGenSingleThreadedLock;
    }

    @Override
    public ChunkLocks getWorldGenChunkLock() {
        return worldGenChunkLock;
    }
}
