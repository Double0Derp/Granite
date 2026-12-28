package dev.granite.old.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.granite.old.Options;
import net.minecraft.block.LeavesBlock;
import net.minecraft.world.World;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Leaves stop a chain of updates after 100 steps, but here every step also tells the leaves around it, and that set the count back
 * to 0: the chain never ended and a stack overflow stopped the server. Mojang's second 0.2.5 switched leaf updates off. This keeps
 * them, and the count now holds for the whole chain.
 */
@Mixin(LeavesBlock.class)
abstract class LeafChainMixin {
    @Unique private static final boolean ON = Options.on("fix-leaf-chain-crash");
    @Shadow private int updatesThisTick;
    @Unique private int granite$inside;

    @Redirect(method = "neighborChanged", at = @At(value = "FIELD", target = "Lnet/minecraft/block/LeavesBlock;updatesThisTick:I", opcode = Opcodes.PUTFIELD))
    private void granite$keepCount(LeavesBlock leaves, int zero) {
        if (!ON || granite$inside == 0) updatesThisTick = zero;
    }

    @WrapMethod(method = "updateLogProximity")
    private void granite$count(World world, int x, int y, int z, Operation<Void> original) {
        granite$inside++;
        try {
            original.call(world, x, y, z);
        } finally {
            granite$inside--;
        }
    }
}
