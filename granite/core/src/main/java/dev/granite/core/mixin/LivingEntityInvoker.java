package dev.granite.core.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public interface LivingEntityInvoker {
    @Invoker("makeBrain")
    Brain<?> granite$makeBrain(Brain.Packed packed);

    @Accessor("brain")
    void granite$setBrain(Brain<?> brain);
}
