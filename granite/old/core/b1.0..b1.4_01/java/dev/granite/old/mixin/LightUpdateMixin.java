package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.granite.old.FastLight;
import net.minecraft.world.LightUpdate;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(LightUpdate.class)
abstract class LightUpdateMixin {
    @WrapMethod(method = "run")
    private void granite$run(World world, Operation<Void> original) {
        if (!FastLight.ON || !FastLight.run((LightUpdate) (Object) this, world)) original.call(world);
    }
}
