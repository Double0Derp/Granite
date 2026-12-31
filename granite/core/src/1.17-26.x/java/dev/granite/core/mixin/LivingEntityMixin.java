package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.core.LoadContext;
import dev.granite.core.PendingBrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * A villager loaded from disk builds its full AI brain three times: in the constructor (empty), when the saved
 * brain is read, and again in refreshBrain once its profession is known. The first one is thrown away untouched,
 * so when the saved data has a Brain tag we give the constructor a bare placeholder instead.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;makeBrain(Lnet/minecraft/world/entity/ai/Brain$Packed;)Lnet/minecraft/world/entity/ai/Brain;"))
    private Brain<?> granite$skipThrowawayBrain(LivingEntity self, Brain.Packed packed) {
        if (LoadContext.loadingWithBrain() && (Object) self instanceof Villager) {
            return new Brain<>();
        }
        return ((LivingEntityInvoker) self).granite$makeBrain(packed);
    }

    /**
     * When a villager is read on the server, its saved brain is built here and then, at the end of
     * Villager.readAdditionalSaveData, packed again and rebuilt by refreshBrain. Keep the saved data
     * instead and let refreshBrain build the brain once from it.
     */
    // The compiler numbers this lambda differently per version (26.2: $2, 26.4: $1); only one calls makeBrain.
    @WrapOperation(method = {"lambda$readAdditionalSaveData$1", "lambda$readAdditionalSaveData$2"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;makeBrain(Lnet/minecraft/world/entity/ai/Brain$Packed;)Lnet/minecraft/world/entity/ai/Brain;"))
    private Brain<?> granite$deferVillagerBrain(LivingEntity self, Brain.Packed packed, Operation<Brain<?>> original) {
        if ((Object) self instanceof Villager && self.level() instanceof ServerLevel) {
            ((PendingBrain) self).granite$setPending(packed);
            return self.getBrain();
        }
        return original.call(self, packed);
    }
}
