package dev.granite.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;

/**
 * Disk cache for concentric-ring structure positions (strongholds). Vanilla recomputes all 128 positions with
 * hundreds of thousands of biome-noise samples on every server start, competing with chunk loading for CPU.
 * The result is a pure function of the seed, placement and biome source, so it is safe to reuse.
 * The cache key fingerprints the biome source by sampling it, so changed datapacks or settings miss the cache.
 */
public final class RingCache {
    private static final Path DIR = Path.of(".granite", "cache", "structure-rings");

    public static String key(long levelSeed, long ringsSeed, Holder<StructureSet> set, ConcentricRingsStructurePlacement p,
                             BiomeSource source, RandomState randomState) {
        StringBuilder b = new StringBuilder(8192);
        b.append("granite-rings-v1;mc=").append(SharedConstants.getCurrentVersion().id())
         .append(";data=").append(SharedConstants.WORLD_VERSION)
         .append(";seed=").append(levelSeed).append(";rings=").append(ringsSeed)
         .append(";set=").append(set.getRegisteredName())
         .append(";d=").append(p.distance()).append(";s=").append(p.spread()).append(";c=").append(p.count())
         .append(";src=").append(source.getClass().getName()).append(";pref=");
        p.preferredBiomes().stream().map(Holder::getRegisteredName).sorted().forEach(n -> b.append(n).append(','));
        b.append(";possible=");
        source.possibleBiomes().stream().map(Holder::getRegisteredName).sorted().forEach(n -> b.append(n).append(','));
        b.append(";samples=");
        var resolver = source.createUncachedResolver(randomState);
        long r = levelSeed ^ 0x5DEECE66DL;
        for (int i = 0; i < 384; i++) {
            r = r * 6364136223846793005L + 1442695040888963407L;
            int qx = (int) (r >> 33) % 8192;          // +-32768 blocks, covers the ring area
            r = r * 6364136223846793005L + 1442695040888963407L;
            int qz = (int) (r >> 33) % 8192;
            int qy = (i % 6) * 8 - 8;                  // y -32..128
            Holder<Biome> h = resolver.getNoiseBiome(qx, qy, qz);
            b.append(h.getRegisteredName()).append('|');
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(b.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static List<ChunkPos> load(String key, int expectedCount) {
        Path f = DIR.resolve(key + ".txt");
        if (!Files.isRegularFile(f)) return null;
        try {
            List<String> lines = Files.readAllLines(f);
            List<ChunkPos> out = new ArrayList<>(lines.size());
            for (String line : lines) {
                if (line.isBlank()) continue;
                int c = line.indexOf(',');
                out.add(new ChunkPos(Integer.parseInt(line.substring(0, c).trim()), Integer.parseInt(line.substring(c + 1).trim())));
            }
            return out.size() == expectedCount ? out : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static void save(String key, List<ChunkPos> positions) {
        try {
            Files.createDirectories(DIR);
            StringBuilder b = new StringBuilder();
            for (ChunkPos p : positions) b.append(p.x()).append(',').append(p.z()).append('\n');
            Path tmp = DIR.resolve(key + ".tmp");
            Files.writeString(tmp, b.toString());
            Files.move(tmp, DIR.resolve(key + ".txt"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            GraniteCore.LOG.warn("Could not save structure ring cache: {}", e.toString());
        }
    }

    private RingCache() { }
}
