package dev.granite.core.mixin;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(NoiseChunk.NoiseInterpolator.class)
public interface NoiseInterpolatorAccessor {
    @Accessor("slice0") double[][] granite$slice0();
    @Accessor("slice1") double[][] granite$slice1();
    @Accessor("noiseFiller") DensityFunction granite$noiseFiller();
}
