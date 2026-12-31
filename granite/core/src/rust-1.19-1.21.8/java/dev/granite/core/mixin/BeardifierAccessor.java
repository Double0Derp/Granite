package dev.granite.core.mixin;

import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Beardifier.class)
public interface BeardifierAccessor {
    @Accessor("BEARD_KERNEL") static float[] granite$kernel() { throw new AssertionError(); }
    @Accessor("pieceIterator") ObjectListIterator<Beardifier.Rigid> granite$pieces();
    @Accessor("junctionIterator") ObjectListIterator<JigsawJunction> granite$junctions();
}
