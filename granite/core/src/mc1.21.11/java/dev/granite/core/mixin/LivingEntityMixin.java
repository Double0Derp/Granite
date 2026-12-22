package dev.granite.core.mixin;

import com.mojang.serialization.Dynamic;
import dev.granite.core.LoadContext;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * A villager read from disk builds a full brain with every AI goal in its constructor, then throws it away when
 * the saved brain is read a moment later. When the saved data has a Brain tag, the constructor gets a bare
 * brain with no memories, sensors or goals instead; nothing reads the brain before the saved one replaces it.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Unique private static final Brain.Provider<LivingEntity> GRANITE$BARE = Brain.provider(List.of(), List.of());

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;makeBrain(Lcom/mojang/serialization/Dynamic;)Lnet/minecraft/world/entity/ai/Brain;"))
    private Brain<?> granite$skipThrowawayBrain(LivingEntity self, Dynamic<?> data) {
        if (LoadContext.loadingWithBrain() && (Object) self instanceof Villager) {
            return GRANITE$BARE.makeBrain(data);
        }
        return ((LivingEntityInvoker) self).granite$makeBrain(data);
    }
}
