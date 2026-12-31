package dev.granite.core.rust;

import dev.granite.core.mixin.AquiferAccessor;
import dev.granite.core.mixin.BeardifierAccessor;
import java.util.List;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;

/** What differs in the terrain code between Minecraft versions (this copy: 1.21.9 to 26.2). */
final class TerrainCompat {
    static List<Beardifier.Rigid> pieces(Object beard) { return ((BeardifierAccessor) beard).granite$pieces(); }
    static List<JigsawJunction> junctions(Object beard) { return ((BeardifierAccessor) beard).granite$junctions(); }

    /** The area with structures, or null if there are none. */
    static BoundingBox area(Object beard) { return ((BeardifierAccessor) beard).granite$affectedBox(); }

    /** The height above which there is only air. */
    static int airAbove(Aquifer aquifer) { return aquifer instanceof AquiferAccessor a ? a.granite$skipSamplingAboveY() : Integer.MAX_VALUE; }
}
