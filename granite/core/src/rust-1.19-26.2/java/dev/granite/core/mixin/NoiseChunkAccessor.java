package dev.granite.core.mixin;

import java.util.List;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(NoiseChunk.class)
public interface NoiseChunkAccessor {
    @Accessor("interpolators") List<NoiseChunk.NoiseInterpolator> granite$interpolators();
    @Accessor("blockStateRule") NoiseChunk.BlockStateFiller granite$blockStateRule();
    @Accessor("beardifier") DensityFunctions.BeardifierOrMarker granite$beardifier();
    @Accessor("cellCountXZ") int granite$cellCountXZ();
    @Accessor("cellWidth") int granite$cellWidth();
    @Accessor("cellHeight") int granite$cellHeight();
    @Invoker("getInterpolatedState") BlockState granite$interpolatedState();
}
