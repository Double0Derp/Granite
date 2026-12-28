package dev.granite.old;

import java.util.concurrent.Callable;
import net.minecraft.nbt.NbtCompound;

/** Added to the chunk storage. Called on the server thread; the result may run on any thread and gives null for no chunk. */
public interface ChunkReader {
    Callable<NbtCompound> granite$reader(int chunkX, int chunkZ);
}
