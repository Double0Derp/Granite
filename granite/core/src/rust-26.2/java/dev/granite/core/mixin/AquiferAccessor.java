package dev.granite.core.mixin;

import net.minecraft.world.level.levelgen.Aquifer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Aquifer.NoiseBasedAquifer.class)
public interface AquiferAccessor {
    @Accessor("skipSamplingAboveY") int granite$skipSamplingAboveY();
}
