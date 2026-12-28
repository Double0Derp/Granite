package dev.granite.old.mixin;

import dev.granite.old.ahead.BiomeStore;
import java.util.List;
import net.minecraft.util.Long2ObjectHashMap;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.biome.BiomeCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BiomeCache.class)
public abstract class BiomeCacheMixin implements BiomeStore {
    @Shadow private Long2ObjectHashMap entriesByChunkPos;
    @Shadow private List entries;
    @Shadow public abstract net.minecraft.world.biome.Biome getBiome(int x, int z);

    @Override public Object granite$entry(int chunkX, int chunkZ) {
        this.getBiome(chunkX << 4, chunkZ << 4);
        return this.entriesByChunkPos.get(ChunkPos.toLong(chunkX, chunkZ));
    }

    @Override public void granite$adopt(int chunkX, int chunkZ, Object entry) {
        long key = ChunkPos.toLong(chunkX, chunkZ);
        if (entry == null || this.entriesByChunkPos.get(key) != null) return;
        this.entriesByChunkPos.put(key, entry); this.entries.add(entry);
        this.getBiome(chunkX << 4, chunkZ << 4); // sets when it was last used
    }
}
