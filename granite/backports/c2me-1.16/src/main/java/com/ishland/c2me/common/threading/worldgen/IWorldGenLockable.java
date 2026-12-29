package com.ishland.c2me.common.threading.worldgen;

import com.ibm.asyncutil.locks.AsyncLock;
import com.ishland.c2me.common.util.ChunkLocks;
import net.minecraft.util.math.ChunkPos;

public interface IWorldGenLockable {

    AsyncLock getWorldGenSingleThreadedLock();

    ChunkLocks getWorldGenChunkLock();

}
