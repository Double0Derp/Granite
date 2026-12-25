package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Reading a villager on the server registers its whole set of AI goals once for the saved brain, again when a
 * baby's age is set, and a last time in the refreshBrain call that ends readAdditionalSaveData. refreshBrain
 * copies only memories and starts from a fresh brain, so every registration before it is discarded, and the
 * villager's activities erase no memories. Granite skips the discarded ones; the villager ends up with the same
 * brain, built once from its final profession and age.
 */
@Mixin(Villager.class)
abstract class VillagerMixin {
    @Unique private boolean granite$loading;
    @Unique private boolean granite$goalsMissing;

    @Shadow private void registerBrainGoals(Brain<Villager> brain) { throw new AssertionError(); }

    @WrapMethod(method = "readAdditionalSaveData")
    private void granite$registerGoalsOnce(ValueInput input, Operation<Void> original) {
        Villager self = (Villager) (Object) this;
        if (!(self.level() instanceof ServerLevel)) {
            original.call(input);
            return;
        }
        granite$loading = true;
        try {
            original.call(input);
        } finally {
            granite$loading = false;
            // Safety net: if the final refreshBrain didn't run, give the brain its goals now.
            if (granite$goalsMissing) {
                granite$goalsMissing = false;
                registerBrainGoals(self.getBrain());
            }
        }
    }

    /** The refreshBrain at the end of readAdditionalSaveData registers the goals for real. */
    @WrapOperation(method = "readAdditionalSaveData", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/npc/villager/Villager;refreshBrain(Lnet/minecraft/server/level/ServerLevel;)V"))
    private void granite$finalRefresh(Villager self, ServerLevel level, Operation<Void> original) {
        granite$loading = false;
        granite$goalsMissing = false;
        original.call(self, level);
    }

    @WrapOperation(method = {"makeBrain", "refreshBrain"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/npc/villager/Villager;registerBrainGoals(Lnet/minecraft/world/entity/ai/Brain;)V"))
    private void granite$skipDiscardedGoals(Villager self, Brain<Villager> brain, Operation<Void> original) {
        if (granite$loading) {
            granite$goalsMissing = true;
            return;
        }
        original.call(self, brain);
    }
}
