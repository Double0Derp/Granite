package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.core.rust.TerrainFill;
import dev.granite.core.rust.TerrainPlan;
import dev.granite.core.rust.TerrainPlanHolder;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.sugar.Local;

/** Reads the terrain formula once for each dimension, before C2ME compiles it. */
@Mixin(RandomState.class)
public class RustRandomStateMixin implements TerrainPlanHolder {
    @Unique private TerrainPlan granite$plan;

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/NoiseRouter;"))
    private NoiseRouter granite$readFormula(NoiseRouter router, DensityFunction.Visitor visitor, Operation<NoiseRouter> original,
                                            @Local(argsOnly = true) NoiseGeneratorSettings settings) {
        NoiseRouter wired = original.call(router, visitor);
        if (TerrainFill.available()) this.granite$plan = TerrainPlan.create(wired, settings.oreVeinsEnabled());
        return wired;
    }

    @Override public TerrainPlan granite$terrainPlan() { return this.granite$plan; }
}
