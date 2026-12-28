package dev.granite.old.mixin;

import dev.granite.old.Options;
import dev.granite.old.light.FastLight;
import net.minecraft.world.LightUpdate;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightUpdate.class)
public abstract class LightUpdateMixin {
    @Unique private static final boolean granite$on = Options.on("fastLighting");

    @Inject(method = "run", at = @At("HEAD"), cancellable = true)
    private void granite$run(World world, CallbackInfo ci) {
        if (granite$on && FastLight.run((LightUpdate) (Object) this, world)) ci.cancel();
    }
}
