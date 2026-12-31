package dev.granite.core.rust;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.levelgen.DensityFunction;

/** The registered name of a terrain formula part, such as minecraft:add. */
final class FormulaNames {
    static String of(DensityFunction f) { return String.valueOf((Object) BuiltInRegistries.DENSITY_FUNCTION_TYPE.getKey(f.codec().codec())); }

    private FormulaNames() { }
}
