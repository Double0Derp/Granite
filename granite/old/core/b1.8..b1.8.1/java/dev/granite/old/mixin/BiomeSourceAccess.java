package dev.granite.old.mixin;

import net.minecraft.world.biome.BiomeCache;
import net.minecraft.world.biome.source.BiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BiomeSource.class)
public interface BiomeSourceAccess { @Accessor("cache") BiomeCache granite$cache(); }
