package dev.granite.core.mixin;

import java.util.List;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Beardifier.class)
public interface BeardifierAccessor {
    @Accessor("BEARD_KERNEL") static float[] granite$kernel() { throw new AssertionError(); }
    @Accessor("pieces") List<Beardifier.Rigid> granite$pieces();
    @Accessor("junctions") List<JigsawJunction> granite$junctions();
    @Accessor("affectedBox") BoundingBox granite$affectedBox();
}
