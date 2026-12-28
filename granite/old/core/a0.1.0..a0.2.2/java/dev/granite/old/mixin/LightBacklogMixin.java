package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.old.Options;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * With more than 100000 light updates waiting, these versions work them off on the spot, and each of those updates may start doing
 * the same again. Up to a0.2.1 that ends in a stack overflow that stops the server without a word; a0.2.2 counts to 10 levels and
 * then waits forever. Here only the outermost call works the updates off; the ones inside it just add to the list.
 */
@Mixin(World.class)
abstract class LightBacklogMixin {
    @Unique private static final boolean ON = Options.on("fix-light-backlog-crash");
    @Unique private boolean granite$workingOff;

    @ModifyConstant(method = "updateLight(Lnet/minecraft/world/LightType;IIIIIIZ)V", constant = @Constant(intValue = 100000))
    private int granite$limit(int limit) {
        return ON && granite$workingOff ? Integer.MAX_VALUE : limit;
    }

    @WrapOperation(method = "updateLight(Lnet/minecraft/world/LightType;IIIIIIZ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;doLightUpdates()Z"))
    private boolean granite$workOff(World world, Operation<Boolean> original) {
        granite$workingOff = true;
        try {
            return original.call(world);
        } finally {
            granite$workingOff = false;
        }
    }
}
