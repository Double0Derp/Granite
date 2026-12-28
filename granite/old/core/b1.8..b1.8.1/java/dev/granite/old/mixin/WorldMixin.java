package dev.granite.old.mixin;

import dev.granite.old.Options;
import dev.granite.old.light.FastLight;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(World.class)
public abstract class WorldMixin {
    @Unique private static final boolean granite$on = Options.on("fastLighting");
    @Unique private final FastLight granite$light = new FastLight();

    @Inject(method = "updateLight(Lnet/minecraft/world/LightType;III)V", at = @At("HEAD"), cancellable = true)
    private void granite$light(LightType type, int x, int y, int z, CallbackInfo ci) {
        if (granite$on && this.granite$light.update((World) (Object) this, type, x, y, z)) ci.cancel();
    }
}
