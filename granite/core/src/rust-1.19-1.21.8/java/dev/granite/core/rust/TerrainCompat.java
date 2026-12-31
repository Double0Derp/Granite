package dev.granite.core.rust;

import dev.granite.core.mixin.BeardifierAccessor;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;

/** What differs in the terrain code between Minecraft versions (this copy: 1.20 to 1.21.8). */
final class TerrainCompat {
    private static final int FAR = 1 << 28;

    static List<Beardifier.Rigid> pieces(Object beard) { return list(((BeardifierAccessor) beard).granite$pieces()); }
    static List<JigsawJunction> junctions(Object beard) { return list(((BeardifierAccessor) beard).granite$junctions()); }

    /** The area with structures; these versions look at every block. */
    static BoundingBox area(Object beard) { return new BoundingBox(-FAR, -FAR, -FAR, FAR, FAR, FAR); }

    /** The height above which there is only air; these versions don't know it. */
    static int airAbove(Aquifer aquifer) { return Integer.MAX_VALUE; }

    /** Minecraft keeps one iterator for the whole chunk and winds it back after every use. */
    private static <T> List<T> list(ObjectListIterator<T> it) {
        List<T> out = new ArrayList<>();
        while (it.hasNext()) out.add(it.next());
        it.back(Integer.MAX_VALUE);
        return out;
    }
}
