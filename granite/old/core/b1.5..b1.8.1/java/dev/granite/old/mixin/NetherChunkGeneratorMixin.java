package dev.granite.old.mixin;

import dev.granite.old.ahead.SeedRandom;
import dev.granite.old.ahead.Terrain;
import java.util.Random;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.chunk.NetherChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Its terrain needs neither biomes nor light, so a copy has nothing left to do for the main thread. */
@Mixin(NetherChunkGenerator.class)
public abstract class NetherChunkGeneratorMixin implements Terrain {
    @Shadow private Random random;
    @Shadow private World world;

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "(J)Ljava/util/Random;"))
    private Random granite$random(long seed) { return new SeedRandom(seed); }

    @Override public ChunkSource granite$copy() { return new NetherChunkGenerator(this.world, this.world.getSeed()); }
    @Override public Random granite$random() { return this.random; }
    @Override public Object granite$extra(int chunkX, int chunkZ) { return null; }
    @Override public boolean granite$ready() { return true; }
    @Override public void granite$finish(WorldChunk chunk, Object extra) { }
}
