package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.granite.core.PendingBrain;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Villager.class)
abstract class VillagerMixin implements PendingBrain {
    @Unique private Brain.Packed granite$pending;

    @Override public Brain.Packed granite$takePending() { Brain.Packed p = granite$pending; granite$pending = null; return p; }
    @Override public void granite$setPending(Brain.Packed packed) { granite$pending = packed; }

    /** refreshBrain normally packs the current brain; while loading, use the saved data it would have produced. */
    @WrapOperation(method = "refreshBrain", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ai/Brain;pack()Lnet/minecraft/world/entity/ai/Brain$Packed;"))
    private Brain.Packed granite$usePending(Brain<?> brain, Operation<Brain.Packed> original) {
        Brain.Packed pending = granite$takePending();
        return pending != null ? pending : original.call(brain);
    }

    /** Safety net: if refreshBrain didn't run, build the saved brain the vanilla way. */
    @Inject(method = "readAdditionalSaveData", at = @At("RETURN"))
    private void granite$flushPending(ValueInput input, CallbackInfo ci) {
        Brain.Packed pending = granite$takePending();
        if (pending != null) {
            LivingEntityInvoker self = (LivingEntityInvoker) this;
            self.granite$setBrain(self.granite$makeBrain(pending));
        }
    }
}
