package dev.granite.old.mixin;

import net.minecraft.world.gen.structure.StrongholdStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(StrongholdStructure.class)
public interface StrongholdStructureAccess { @Accessor("positionsFound") boolean granite$found(); }
