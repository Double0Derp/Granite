package dev.granite.core.rust;

import net.minecraft.core.Registry;
import net.minecraft.world.level.levelgen.DensityFunction;

/** The registered name of a terrain formula part, such as minecraft:add. */
final class FormulaNames {
    static String of(DensityFunction f) { return String.valueOf((Object) Registry.DENSITY_FUNCTION_TYPES.getKey(f.codec().codec())); }

    private FormulaNames() { }
}
